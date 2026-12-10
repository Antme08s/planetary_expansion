package dev.antme08.planetaryexpansion.oxygen;

import dev.devce.rocketnautics.api.orbit.AtmosphereFlags;
import dev.devce.rocketnautics.content.physics.GlobalSpacePhysicsHandler;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

/**
 * Habitaciones con aire de los detectores de oxígeno (bases fijas). Solo se usa en el servidor.
 *
 * <p>Una habitación es el conjunto de bloques de aire alcanzables desde el detector sin atravesar ningún bloque con
 * colisión. Está cerrada si ese conjunto cabe en {@link #MAX_CELLS} y no llega a un trozo sin cargar; si no, "se escapa".
 * Se tratan como hueco las puertas, trampillas y portones abiertos. Los demás bloques con colisión (cristal, paneles,
 * escalones, losas...) cuentan como pared, así que una ventana de paneles no rompe el cierre.
 */
public final class OxygenRooms {
    private OxygenRooms() {}

    /** Habitaciones más grandes que esto se consideran abiertas (el exterior de un planeta nunca se acaba). */
    public static final int MAX_CELLS = 4096;

    public record Room(boolean sealed, LongOpenHashSet cells) {
        public static final Room LEAKING = new Room(false, new LongOpenHashSet());
    }

    /** Por dimensión: casilla (BlockPos.asLong) → posición del detector que la cubre. */
    private static final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<BlockPos>> BY_CELL = new HashMap<>();
    /** Por dimensión: detector → casillas que tiene anotadas, para poder quitarlas. */
    private static final Map<ResourceKey<Level>, Map<BlockPos, LongOpenHashSet>> BY_DETECTOR = new HashMap<>();

    private static boolean passable(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock || state.getBlock() instanceof FenceGateBlock) {
            return state.getValue(BlockStateProperties.OPEN) || state.getCollisionShape(level, pos).isEmpty();
        }
        return state.getCollisionShape(level, pos).isEmpty();
    }

    /** Recorre la habitación que rodea al detector (anchura primero, hasta {@link #MAX_CELLS} bloques). */
    public static Room scan(Level level, BlockPos origin) {
        return scan(level, origin, MAX_CELLS);
    }

    public static Room scan(Level level, BlockPos origin, int maxCells) {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList queue = new LongArrayList();
        BlockPos.MutableBlockPos cur = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.values()) {
            BlockPos n = origin.relative(d);
            if (!level.isLoaded(n)) return Room.LEAKING;
            if (passable(level.getBlockState(n), level, n) && seen.add(n.asLong())) queue.add(n.asLong());
        }
        for (int head = 0; head < queue.size(); head++) {
            if (queue.size() > maxCells) return Room.LEAKING;
            cur.set(queue.getLong(head));
            for (Direction d : Direction.values()) {
                next.setWithOffset(cur, d);
                if (next.equals(origin)) continue;
                long key = next.asLong();
                if (seen.contains(key)) continue;
                if (!level.isLoaded(next)) return Room.LEAKING;
                if (!passable(level.getBlockState(next), level, next)) continue;
                seen.add(key);
                queue.add(key);
            }
        }
        return seen.isEmpty() ? Room.LEAKING : new Room(true, seen);
    }

    /** Apunta la habitación de un detector (la anterior se borra); una habitación sin aire se borra sin más. */
    public static void publish(Level level, BlockPos detector, Room room) {
        unpublish(level, detector);
        if (!room.sealed()) return;
        Long2ObjectOpenHashMap<BlockPos> cells = BY_CELL.computeIfAbsent(level.dimension(), k -> new Long2ObjectOpenHashMap<>());
        for (long c : room.cells()) cells.put(c, detector);
        BY_DETECTOR.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(detector, room.cells());
    }

    /** ¿Sigue apuntada esta casilla (de alguna habitación)? Sirve para saber si otro detector borró la habitación compartida. */
    static boolean isPublished(Level level, long cell) {
        Long2ObjectOpenHashMap<BlockPos> cells = BY_CELL.get(level.dimension());
        return cells != null && cells.containsKey(cell);
    }

    public static void unpublish(Level level, BlockPos detector) {
        Map<BlockPos, LongOpenHashSet> mine = BY_DETECTOR.get(level.dimension());
        if (mine == null) return;
        LongOpenHashSet old = mine.remove(detector);
        Long2ObjectOpenHashMap<BlockPos> cells = BY_CELL.get(level.dimension());
        if (old == null || cells == null) return;
        for (long c : old) {
            // solo se quita si la casilla sigue siendo de este detector (dos detectores pueden cubrir la misma habitación)
            if (detector.equals(cells.get(c))) cells.remove(c);
        }
    }

    /** ¿Está este punto dentro de una habitación con aire de un distribuidor? */
    public static boolean breathable(Level level, Vec3 p) {
        if (level == null || level.isClientSide) return false;
        Long2ObjectOpenHashMap<BlockPos> cells = BY_CELL.get(level.dimension());
        if (cells == null || cells.isEmpty()) return false;
        return covered(level, cells, p);
    }

    private static final long NONE = Long.MIN_VALUE;

    /**
     * Casilla de la habitación que cubre el punto {@code p}, o {@link #NONE}. Normalmente es la casilla del propio punto; pero
     * si el punto está en una casilla con colisión parcial (una puerta o trampilla cerrada, una losa, un panel...), que la
     * búsqueda no cuenta como aire, se mira si el punto está del lado de una casilla vecina de la habitación: así pegarse a una
     * puerta cerrada por dentro no cuenta como estar fuera (1.0.5). Por el lado de fuera no vale, porque entonces el vecino con
     * aire no es de la habitación.
     */
    static long cellFor(Level level, Vec3 p, java.util.function.LongPredicate has) {
        BlockPos at = BlockPos.containing(p);
        if (has.test(at.asLong())) return at.asLong();
        net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
        if (shape.isEmpty()) return NONE;
        // casilla con colisión parcial (puerta, trampilla, losa, panel...): vale si desde el punto se llega en línea recta al
        // centro de una casilla vecina de la habitación sin atravesar la forma de esta casilla. Una puerta cerrada tapa la cara
        // por la que no estás; una abierta deja pasar por el hueco.
        for (Direction d : Direction.values()) {
            BlockPos n = at.relative(d);
            if (!has.test(n.asLong())) continue;
            if (shape.clip(p, Vec3.atCenterOf(n), at) == null) return n.asLong();
        }
        return NONE;
    }

    /** Fuentes de aire ajenas (difusor / oxigenador creativo de Deep Seas sin física) cuya habitación vale hasta el tick indicado. */
    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> FOREIGN_UNTIL = new HashMap<>();

    /** Marca (o quita) una fuente ajena como activa: vale 60 ticks, y {@link FixedSources} la renueva cada segundo. */
    public static void markForeign(net.minecraft.server.level.ServerLevel level, BlockPos source, boolean active) {
        Map<BlockPos, Long> m = FOREIGN_UNTIL.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        if (active) m.put(source.immutable(), level.getGameTime() + 60);
        else m.remove(source);
    }

    private static boolean covered(Level level, Long2ObjectOpenHashMap<BlockPos> cells, Vec3 p) {
        long key = cellFor(level, p, cells::containsKey);
        if (key == NONE) return false;
        BlockPos det = cells.get(key);
        if (det == null) return false;
        if (level.getBlockEntity(det) instanceof OxygenDetectorBlockEntity be) return be.isActive();
        Map<BlockPos, Long> f = FOREIGN_UNTIL.get(level.dimension());
        Long until = f == null ? null : f.get(det);
        return until != null && until >= level.getGameTime();
    }

    /** Para una criatura: vale que esté dentro la cabeza, los pies o el centro del cuerpo (la cabeza puede caer en un bloque parcial). */
    private static boolean breathableBody(LivingEntity e) {
        Level level = e.level();
        Long2ObjectOpenHashMap<BlockPos> cells = BY_CELL.get(level.dimension());
        if (cells == null || cells.isEmpty()) return false;
        return covered(level, cells, e.getEyePosition())
                || covered(level, cells, e.position())
                || covered(level, cells, new Vec3(e.getX(), e.getY() + e.getBbHeight() / 2.0, e.getZ()));
    }

    /**
     * ¿Está esta entidad en una habitación con aire de un distribuidor o de una fuente de Deep Seas sin física? En el servidor
     * mira las habitaciones apuntadas; en el cliente (solo el jugador local) repite el cálculo con lo que ve.
     */
    public static boolean hasAir(net.minecraft.world.entity.player.Player player) {
        if (player.level().isClientSide) {
            if (!player.isLocalPlayer()) return false;
            // lo que diga el servidor manda (1.0.5); el cálculo propio solo si todavía no ha llegado su aviso
            int says = RoomAirSync.serverSays(player.level().getGameTime());
            if (says != 0) return says > 0;
            return clientBreathable(player);
        }
        return breathableBody(player);
    }

    private static final Map<java.util.UUID, Long> LAST_REPORT = new HashMap<>();

    /**
     * 1.0.5, para encontrar fallos: si un jugador se queda sin aire con un distribuidor encendido a menos de 48 bloques,
     * se apunta en el registro dónde tiene la cabeza, qué hay ahí y si esa casilla es de la habitación (como mucho cada 10 s).
     */
    private static void report(net.minecraft.server.level.ServerPlayer player) {
        Map<BlockPos, LongOpenHashSet> mine = BY_DETECTOR.get(player.level().dimension());
        if (mine == null || mine.isEmpty()) return;
        long now = player.level().getGameTime();
        Long last = LAST_REPORT.get(player.getUUID());
        if (last != null && now - last < 200) return;
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        for (Map.Entry<BlockPos, LongOpenHashSet> e : mine.entrySet()) {
            if (e.getKey().distSqr(eye) > 48 * 48) continue;
            LAST_REPORT.put(player.getUUID(), now);
            StringBuilder around = new StringBuilder();
            for (Direction d : Direction.values()) {
                BlockPos n = eye.relative(d);
                around.append(' ').append(d.getName()).append('=').append(e.getValue().contains(n.asLong()) ? "aire" : "no");
            }
            dev.antme08.planetaryexpansion.PlanetaryExpansion.LOGGER.info(
                    "[Oxígeno] {} sin aire cerca del distribuidor {} (habitación de {} bloques): cabeza en {} ({}), pies {} en habitación={}, vecinos:{}",
                    player.getName().getString(), e.getKey(), e.getValue().size(), eye, player.level().getBlockState(eye),
                    player.blockPosition(), e.getValue().contains(player.blockPosition().asLong()), around);
            return;
        }
    }

    // ---- Cliente (1.0.5) ----
    // Minecraft calcula el aire también en el cliente y lo "predice": si allí Cosmonautics dice que no se respira, las
    // burbujas bajan solas aunque el servidor lo mantenga lleno. Por eso el cliente repite la comprobación con los
    // distribuidores que ve (encendidos según su estado LIT, que sí llega) y su propio recorrido de la habitación.
    private static final java.util.Set<BlockPos> CLIENT_DETECTORS = new java.util.HashSet<>();
    private static final Map<BlockPos, Room> CLIENT_ROOMS = new HashMap<>();
    private static long clientScanTime = Long.MIN_VALUE;

    static void clientAdd(BlockPos pos) { CLIENT_DETECTORS.add(pos.immutable()); }

    static void clientRemove(BlockPos pos) { CLIENT_DETECTORS.remove(pos); CLIENT_ROOMS.remove(pos); }

    private static java.util.List<FixedSources.Found> clientForeign = java.util.List.of();
    private static long clientForeignTime = Long.MIN_VALUE;
    /** Hasta qué tick (del cliente) se da por buena la última comprobación positiva: evita que un solo tick dudoso baje las burbujas. */
    private static long clientOkUntil = Long.MIN_VALUE;

    private static boolean clientBreathable(LivingEntity e) {
        Level level = e.level();
        long now = level.getGameTime();
        if (now <= clientOkUntil && now >= clientOkUntil - 10) return true;
        if (now - clientForeignTime >= 20 || now < clientForeignTime) {
            clientForeignTime = now;
            clientForeign = FixedSources.find(level, e.blockPosition());
        }
        if (CLIENT_DETECTORS.isEmpty() && clientForeign.isEmpty()) return false;
        boolean rescan = now - clientScanTime >= 10 || now < clientScanTime;
        if (rescan) clientScanTime = now;
        Vec3 eyeP = e.getEyePosition();
        Vec3 feetP = e.position();
        Vec3 midP = new Vec3(e.getX(), e.getY() + e.getBbHeight() / 2.0, e.getZ());
        BlockPos eye = BlockPos.containing(eyeP);
        for (BlockPos det : CLIENT_DETECTORS) {
            if (det.distSqr(eye) > 64 * 64) continue;
            BlockState st = level.getBlockState(det);
            if (!(st.getBlock() instanceof OxygenDetectorBlock) || !st.getValue(OxygenDetectorBlock.LIT)) { CLIENT_ROOMS.remove(det); continue; }
            Room room = CLIENT_ROOMS.get(det);
            if (room == null || rescan) {
                room = scan(level, det);
                CLIENT_ROOMS.put(det, room);
            }
            if (room.sealed() && (cellFor(level, eyeP, room.cells()::contains) != NONE || cellFor(level, feetP, room.cells()::contains) != NONE
                    || cellFor(level, midP, room.cells()::contains) != NONE)) { clientOkUntil = now + 10; return true; }
        }
        for (FixedSources.Found f : clientForeign) {
            if (f.be().isRemoved() || f.pos().distSqr(eye) > 64 * 64) continue;
            if (!FixedSources.active(level, f)) { CLIENT_ROOMS.remove(f.pos()); continue; }
            Room room = CLIENT_ROOMS.get(f.pos());
            if (room == null || rescan) {
                room = scan(level, f.pos(), f.kind().maxCells);
                CLIENT_ROOMS.put(f.pos(), room);
            }
            if (room.sealed() && (cellFor(level, eyeP, room.cells()::contains) != NONE || cellFor(level, feetP, room.cells()::contains) != NONE
                    || cellFor(level, midP, room.cells()::contains) != NONE)) { clientOkUntil = now + 10; return true; }
        }
        return false;
    }

    /**
     * 1.0.5: el cliente no predice la pérdida de aire del jugador local en un lugar sin aire. Antes el cliente calculaba por su
     * cuenta si había aire (con sus propias lecturas de bloques) y, si se equivocaba aunque fuera un tick, las burbujas bajaban
     * solas mientras el servidor, que no cambiaba su valor, no las corregía: dentro de la sala se veían bajar y no pasaba nada,
     * y al salir saltaban a lleno. Ahora el cliente solo muestra el aire que manda el servidor (que sí lo envía cuando baja).
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingBreatheClient(LivingBreatheEvent event) {
        LivingEntity entity = event.getEntity();
        if (!entity.level().isClientSide || event.canBreathe() || !(entity instanceof net.minecraft.world.entity.player.Player player)
                || !player.isLocalPlayer()) return;
        EnumSet<AtmosphereFlags> flags = RoomAir.rawFlags(player);
        if (flags != null && flags.contains(AtmosphereFlags.DROWNING)) event.setConsumeAirAmount(0);
    }

    /**
     * HIGH, como el de Deep Seas: después de Cosmonautics (HIGHEST, que quita el aire) y antes de Create (LOW), que
     * gasta el aire del traje. Solo actúa donde falta el aire por la bandera "drowning" de Cosmonautics.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingBreathe(LivingBreatheEvent event) {
        if (event.canBreathe()) return;
        LivingEntity entity = event.getEntity();
        boolean client = entity.level().isClientSide;
        if (client && !(entity instanceof net.minecraft.world.entity.player.Player)) return;
        EnumSet<AtmosphereFlags> flags = GlobalSpacePhysicsHandler.getFlags(entity);
        if (flags == null || !flags.contains(AtmosphereFlags.DROWNING)) return;
        if (client) {
            if (entity instanceof net.minecraft.world.entity.player.Player cp && hasAir(cp)) event.setCanBreathe(true);
            return;
        }
        if (breathableBody(entity)) {
            event.setCanBreathe(true);
            // El cliente predice el aire por su cuenta: si un tick dudoso le baja el aire, el servidor no lo corrige porque su valor no
            // cambia. Una vez por segundo se fuerza el envío del valor real (dos cambios seguidos dejan el dato marcado como sucio).
            if (entity instanceof net.minecraft.server.level.ServerPlayer sp && sp.tickCount % 20 == 0) {
                int air = sp.getAirSupply();
                sp.setAirSupply(air - 1);
                sp.setAirSupply(air);
            }
        } else if (entity instanceof net.minecraft.server.level.ServerPlayer player) {
            report(player);
        }
    }
}
