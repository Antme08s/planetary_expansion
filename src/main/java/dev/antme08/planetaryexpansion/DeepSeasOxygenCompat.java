package dev.antme08.planetaryexpansion;

import com.maxenonyme.createsubmarine.submarine.compartment.CompartmentTracker;
import dev.devce.rocketnautics.api.orbit.AtmosphereFlags;
import dev.devce.rocketnautics.content.physics.GlobalSpacePhysicsHandler;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;

import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;

/**
 * Puente entre el aire de Cosmonautics y los difusores de oxígeno de Create Deep Seas.
 *
 * Cosmonautics (prioridad HIGHEST) marca canBreathe = false a toda entidad que esté en una
 * capa de atmósfera con la bandera "drowning" (Luna, Marte, Ignis, espacio...).
 *
 * Deep Seas considera "sellado" el interior de los compartimentos de una nave de Sable que
 * tiene un difusor de oxígeno activo, y ahí dentro anula el agua para que se pueda respirar.
 * Aquí aplicamos la misma regla al vacío: si los ojos de la entidad están dentro de un
 * compartimento sellado por Deep Seas, vuelve a poder respirar.
 *
 * Solo se actúa cuando la falta de aire viene de Cosmonautics (bandera "drowning"), así no
 * se interfiere con el agua normal ni con otros mods.
 */
public final class DeepSeasOxygenCompat {
    private DeepSeasOxygenCompat() {}

    /** Las naves con oxígeno de Deep Seas también protegen de los golpes de arena y del frío. */
    public static void installStormShelter() {
        dev.antme08.planetaryexpansion.weather.StormShelter.addSealedCheck(DeepSeasOxygenCompat::sealed);
    }

    /**
     * HIGH: después de Cosmonautics (HIGHEST, quita el aire) y antes de Create (LOW), que gasta el aire
     * del traje cuando no se puede respirar. Así, dentro de una estructura con oxígeno el traje no gasta
     * aire (hasta 0.4.3 iba en LOW, después de Create, y el traje seguía gastando).
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingBreathe(LivingBreatheEvent event) {
        if (event.canBreathe()) return;

        LivingEntity entity = event.getEntity();
        // 1.0.5.2: un pez dentro del agua no necesita aire de ninguna atmósfera: no se le quita (en los acuarios de las naves no
        // hay "aire" sellado que Deep Seas reconozca, y a gran altura se ahogaban).
        if (entity instanceof net.minecraft.world.entity.animal.WaterAnimal && entity.isInWaterOrBubble()) {
            event.setCanBreathe(true);
            return;
        }
        // 1.0.5.2: a más de medio bloque por tick la criatura va un tick por detrás de la nave y su cabeza cae fuera del
        // compartimento sellado aunque vaya dentro (los animales se ahogaban al subir). Mientras la nave va rápida no se les quita el aire.
        if (!(entity instanceof net.minecraft.server.level.ServerPlayer) && !(entity instanceof net.minecraft.world.entity.player.Player)
                && dev.antme08.planetaryexpansion.transporter.ShipDamageShield.fastShipSpeed(entity) >= dev.antme08.planetaryexpansion.transporter.ShipDamageShield.MIN_SPEED) {
            event.setCanBreathe(true);
            return;
        }
        EnumSet<AtmosphereFlags> flags = GlobalSpacePhysicsHandler.getFlags(entity);
        if (flags == null || !flags.contains(AtmosphereFlags.DROWNING)) return;

        if (sealed(entity.level(), entity.getEyePosition()) || inGrace(entity)) {
            event.setCanBreathe(true);
        } else if (entity instanceof net.minecraft.server.level.ServerPlayer player) {
            report(player);
        }
    }

    /** ¿Está el jugador dentro de una nave con oxígeno de Deep Seas (o de una recién llegada que aún se está calculando)? */
    public static boolean breathableShip(LivingEntity entity) {
        return sealed(entity.level(), entity.getEyePosition()) || inGrace(entity);
    }

    /** Plazo (ms) que se da a una nave recién llegada para que Deep Seas vuelva a calcular su oxígeno. */
    private static final long GRACE_MS = 90_000L;
    /** Nave nueva (tras un viaje de dimensión) → hasta cuándo (reloj real) se le da el beneficio de la duda. */
    private static final Map<UUID, Long> GRACE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<UUID, Long> GRACE_START = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 1.0.5: al cambiar de dimensión la nave recibe una id nueva y Deep Seas guarda sus compartimentos por id, así que
     * la nave llega "sin oxígeno" hasta que el difusor la vuelve a escanear: los animales de dentro se ahogaban en
     * Cerulea nada más llegar. Si la nave de origen tenía algún compartimento con oxígeno, la nueva queda en periodo de
     * gracia: sus ocupantes respiran dentro de ella hasta que Deep Seas la tenga calculada (o pasen 90 s). Se llama una
     * vez por cada bloque movido (es barato y repetirlo no cambia nada).
     */
    public static void noteTransfer(Map<UUID, dev.egg.DimensionalSable.Pair<UUID, net.minecraft.core.Vec3i>> map) {
        try {
            if (map == null || map.isEmpty()) return;
            long now = System.currentTimeMillis();
            for (Map.Entry<UUID, dev.egg.DimensionalSable.Pair<UUID, net.minecraft.core.Vec3i>> e : map.entrySet()) {
                if (e.getKey() == null || e.getValue() == null || e.getValue().first() == null) continue;
                UUID fresh = e.getValue().first();
                if (GRACE.containsKey(fresh) || !CompartmentTracker.hasAnySealed(e.getKey())) continue;
                GRACE.put(fresh, now + GRACE_MS);
                GRACE_START.put(fresh, now);
                PlanetaryExpansion.LOGGER.info("[Oxígeno] la nave {} (antes {}) tenía oxígeno y viaja de dimensión: periodo de gracia hasta que Deep Seas la recalcule",
                        fresh, e.getKey());
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean inGrace(LivingEntity entity) {
        if (GRACE.isEmpty()) return false;
        try {
            long now = System.currentTimeMillis();
            Level level = entity.level();
            Vec3 eye = entity.getEyePosition();
            boolean inside = false;
            for (Map.Entry<UUID, Long> e : GRACE.entrySet()) {
                UUID id = e.getKey();
                long started = GRACE_START.getOrDefault(id, now);
                if (CompartmentTracker.hasAnySealed(id)) {
                    GRACE.remove(id);
                    GRACE_START.remove(id);
                    PlanetaryExpansion.LOGGER.info("[Oxígeno] la nave {} ya tiene su oxígeno calculado, {} s después de llegar", id, (now - started) / 1000);
                    continue;
                }
                if (now > e.getValue()) {
                    GRACE.remove(id);
                    GRACE_START.remove(id);
                    PlanetaryExpansion.LOGGER.warn("[Oxígeno] la nave {} sigue sin oxígeno calculado tras {} s: se acaba el periodo de gracia", id, (now - started) / 1000);
                    continue;
                }
                if (inside) continue;
                var access = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level).getSubLevel(id);
                if (access instanceof dev.ryanhcode.sable.sublevel.SubLevel sub && !sub.isRemoved()) {
                    var b = sub.boundingBox();
                    inside = eye.x >= b.minX() - 1 && eye.x <= b.maxX() + 1 && eye.y >= b.minY() - 1 && eye.y <= b.maxY() + 1
                            && eye.z >= b.minZ() - 1 && eye.z <= b.maxZ() + 1;
                }
            }
            return inside;
        } catch (Throwable t) {
            return false;
        }
    }

    private static final Map<UUID, Long> LAST_REPORT = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 1.0.4.1, para encontrar fallos: si un jugador se queda sin aire pegado a una nave que tiene algún compartimento
     * con oxígeno, se apunta en el registro qué bloque tiene en la cabeza y qué hay alrededor (como mucho cada 10 s).
     */
    private static void report(net.minecraft.server.level.ServerPlayer player) {
        long now = player.level().getGameTime();
        Long last = LAST_REPORT.get(player.getUUID());
        if (last != null && now - last < 200) return;
        try {
            Level level = player.level();
            Vec3 p = player.getEyePosition();
            for (Map.Entry<UUID, SubLevelAccess> e : CompartmentTracker.getSubsSnapshot().entrySet()) {
                dev.ryanhcode.sable.sublevel.SubLevel sub = serverSide(level, e.getKey(), e.getValue());
                if (sub == null) continue;
                AABB box = CompartmentTracker.getWorldAABB(e.getKey());
                if (box == null || !box.inflate(1.5).contains(p) || !CompartmentTracker.hasAnySealed(e.getKey())) continue;
                LAST_REPORT.put(player.getUUID(), now);
                Vec3 local = sub.logicalPose().transformPositionInverse(p);
                BlockPos cell = BlockPos.containing(local);
                StringBuilder around = new StringBuilder();
                for (Direction d : Direction.values()) {
                    BlockPos n = cell.relative(d);
                    boolean in = CompartmentTracker.isInSealedExact(level, sub.logicalPose().transformPosition(Vec3.atCenterOf(n)));
                    around.append(' ').append(d.getName()).append('=').append(level.getBlockState(n).getBlock().getDescriptionId())
                            .append(in ? "(aire)" : "");
                }
                dev.antme08.planetaryexpansion.Diag.info("[Oxígeno] {} sin aire junto a una nave con oxígeno: cabeza en {} local {} ({}),{}",
                        player.getName().getString(), level.getBlockState(cell), cell,
                        String.format("%.2f %.2f %.2f", local.x - cell.getX(), local.y - cell.getY(), local.z - cell.getZ()), around);
                return;
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 1.0.4.1 (v45): Deep Seas guarda en una sola lista (estática, compartida en un mundo de un jugador) las naves del
     * servidor y las del cliente, con la misma UUID, así que a ratos lo que hay ahí es la copia del cliente. Antes se
     * saltaba la nave cuando no era la del servidor y, mientras tanto, el hueco del copycat dejaba de contar como
     * interior (por eso el aire bajaba a tirones y nada lo apuntaba). Ahora se busca la nave por su dimensión y se usa
     * siempre la copia del mundo que se está mirando.
     */
    private static dev.ryanhcode.sable.sublevel.SubLevel serverSide(Level level, UUID id, SubLevelAccess access) {
        if (!(access instanceof dev.ryanhcode.sable.sublevel.SubLevel sub) || sub.isRemoved()) return null;
        if (sub.getLevel() == level) return sub;
        if (sub.getLevel() == null || sub.getLevel().dimension() != level.dimension()) return null;
        try {
            SubLevelAccess own = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level).getSubLevel(id);
            if (own instanceof dev.ryanhcode.sable.sublevel.SubLevel s && !s.isRemoved()) return s;
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * ¿Está este punto dentro de un compartimento con oxígeno?
     * <p>
     * 1.0.4.1: Deep Seas trata cada bloque con datos (copycats, etc.) como pared entera aunque sea un panel, un escalón o
     * una viga, así que si la cabeza de un jugador o de un animal entra en el hueco libre de uno (pegado a la pared o en
     * una esquina), ese hueco no cuenta como interior y se ahoga. Si el punto cae dentro de un bloque así de la nave, se
     * miran los huecos vecinos por las caras que ese bloque no tapa del todo (según su forma real, con su material): si
     * alguno es interior, se respira. Las caras tapadas por el bloque no cuentan, así que desde fuera del casco no se
     * cuela aire.
     */
    public static boolean sealed(Level level, Vec3 p) {
        if (CompartmentTracker.isInSealedExact(level, p)) return true;
        try {
            for (Map.Entry<UUID, SubLevelAccess> e : CompartmentTracker.getSubsSnapshot().entrySet()) {
                dev.ryanhcode.sable.sublevel.SubLevel sub = serverSide(level, e.getKey(), e.getValue());
                if (sub == null) continue;
                AABB box = CompartmentTracker.getWorldAABB(e.getKey());
                if (box == null || !box.inflate(1.5).contains(p)) continue;
                Pose3dc pose = sub.logicalPose();
                Vec3 local = pose.transformPositionInverse(p);
                BlockPos cell = BlockPos.containing(local);
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(cell);
                if (st.isAir()) continue;
                net.minecraft.world.phys.shapes.VoxelShape shape = st.getCollisionShape(level, cell);
                if (shape.isEmpty() || net.minecraft.world.level.block.Block.isShapeFullBlock(shape)) continue;
                Vec3 c = Vec3.atCenterOf(cell);
                for (Direction dir : Direction.values()) {
                    // 1.0.4.1 (v35): solo se descartan las caras tapadas del todo. Una rampa (copycat slope) o una
                    // escalera tocan todas las caras, pero dejan libre parte de algunas, y por ahí sigue el aire
                    if (net.minecraft.world.level.block.Block.isFaceFull(shape, dir)) continue;
                    Vec3 n = c.add(dir.getStepX(), dir.getStepY(), dir.getStepZ());
                    if (CompartmentTracker.isInSealedExact(level, pose.transformPosition(n))) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
