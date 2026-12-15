package dev.antme08.planetaryexpansion.transporter;

import dev.antme08.planetaryexpansion.DeepSeasOxygenCompat;
import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 1.0.5: naves unidas que salen (o entran) juntas a un planeta.
 * <p>
 * Cosmonautics ya pasa de dimensión, junto con una nave, todas las que Sable sabe que están unidas a ella (resortes,
 * cuerdas, articulaciones…: bloques que declaran la unión), y trae arreglos para que las uniones de Create y Simulated
 * sigan apuntando a la nave correcta al llegar (cada nave cambia de id y de sitio al viajar). Aquí:
 * <ul>
 *   <li><b>Imanes</b>: dos imanes de redstone de Simulated que se atraen no son una unión para Sable, así que la nave
 *   sujeta con imanes se quedaba atrás. Se añaden al grupo las naves con imanes emparejados con los del grupo.</li>
 *   <li><b>Lo que va encima o dentro</b> (un vehículo de Aeronautics aparcado en la cubierta, una caja con física en
 *   la bodega): viaja con la nave que lo lleva, aunque no esté sujeto ({@link #resting}).</li>
 *   <li><b>Uniones de otros mods</b> (Gadgets &amp; Gizmos, Absolute Kinematics, Aeronautics Utility Objects): se
 *   registran arreglos para que, al llegar, apunten a la nueva id de la otra nave y a la nueva posición de su bloque.</li>
 *   <li>Cualquier otra referencia a una nave del grupo que quede en los datos de un bloque (su id) se cambia a la id
 *   nueva ({@link ShipGroupsLegacy#remapIds}); las ids son únicas, así que solo cambia lo que de verdad apunta a esa nave.</li>
 * </ul>
 * Lo que usa la API antigua de Dimensional Sable (la que trae Cosmonautics dentro, paquete {@code dev.egg}) está en
 * {@link ShipGroupsLegacy}, que solo se carga si esa API existe: con Dimensional Sable 1.1.0 (paquete
 * {@code dev.egg.dimensionalsable}) esas clases no están y cargarlas aquí impedía arrancar el mod (issue #6).
 */
public final class ShipGroups {
    private ShipGroups() {}

    private static final int MAX_GROUP = 64;
    private static boolean magnetsFailed;
    private static Field magnetMapField, pairMapField, pos1Field, pos2Field, aliveField;

    /** El grupo que viaja con esta nave: las unidas según Sable, más las sujetas con imanes (y las unidas a esas). */
    public static Collection<SubLevel> chain(SubLevel start) {
        return group(start, true);
    }

    /** Igual que {@link #chain}, sin apuntarlo en el registro (para lo que se llama en cada tick). */
    public static Collection<SubLevel> group(SubLevel start, boolean log) {
        Collection<SubLevel> base = SubLevelHelper.getConnectedChain(start);
        Set<SubLevel> group = new LinkedHashSet<>(base);
        int magnets = 0, carried = 0, loaded = 0;
        Level level = start.getLevel();
        Map<SubLevel, Set<SubLevel>> pairs = Map.of();
        try {
            pairs = magnetPairs(level);
        } catch (Throwable t) {
            if (!magnetsFailed) {
                magnetsFailed = true;
                PlanetaryExpansion.LOGGER.warn("[Naves] No se pudieron mirar los imanes al cambiar de dimensión", t);
            }
        }
        ArrayDeque<SubLevel> todo = new ArrayDeque<>(group);
        while (!todo.isEmpty() && group.size() < MAX_GROUP) {
            SubLevel s = todo.poll();
            Set<SubLevel> next = new LinkedHashSet<>();
            for (SubLevel other : pairs.getOrDefault(s, Set.of()))
                if (!group.contains(other) && next.add(other)) magnets++;
            for (SubLevel other : remnantPieces(level, s))
                if (!group.contains(other) && next.add(other)) loaded++;
            // lo que la nave necesita cargado con ella (p. ej. las patas de un caminante de Let It Walk, que no
            // declaran unión pero sí que se cargan juntas)
            if (s instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel ss) {
                try {
                    for (SubLevel other : SubLevelHelper.getLoadingDependencyChain(ss))
                        if (!group.contains(other) && next.add(other)) loaded++;
                } catch (Throwable ignored) {
                }
            }
            try {
                for (SubLevel other : resting(level, s))
                    if (!group.contains(other) && next.add(other)) carried++;
            } catch (Throwable t) {
                if (!restingFailed) {
                    restingFailed = true;
                    PlanetaryExpansion.LOGGER.warn("[Naves] No se pudo mirar qué va encima de la nave", t);
                }
            }
            for (SubLevel other : next) {
                if (other == null || other.isRemoved() || other.getLevel() != level) continue;
                for (SubLevel linked : SubLevelHelper.getConnectedChain(other)) {
                    if (linked != null && !linked.isRemoved() && linked.getLevel() == level && group.add(linked))
                        todo.add(linked);
                }
            }
        }
        if (log && group.size() > 1) {
            PlanetaryExpansion.LOGGER.info("[Naves] Viajan juntas {} naves ({} unidas, {} con imanes, {} cargadas juntas, {} encima o dentro de otra)",
                    group.size(), base.size() - 1, magnets, loaded, carried);
            // 1.0.5.3 (diagnóstico): dónde estaba cada jugador cercano respecto a las naves del grupo en el momento de viajar
            try {
                for (net.minecraft.server.level.ServerPlayer pl : level.getServer() == null ? java.util.List.<net.minecraft.server.level.ServerPlayer>of()
                        : level.getServer().getPlayerList().getPlayers()) {
                    if (pl.level() != level) continue;
                    double best = Double.MAX_VALUE;
                    for (SubLevel g : group) {
                        var b = g.boundingBox();
                        double dx = Math.max(Math.max(b.minX() - pl.getX(), 0), pl.getX() - b.maxX());
                        double dy = Math.max(Math.max(b.minY() - pl.getY(), 0), pl.getY() - b.maxY());
                        double dz = Math.max(Math.max(b.minZ() - pl.getZ(), 0), pl.getZ() - b.maxZ());
                        best = Math.min(best, Math.sqrt(dx * dx + dy * dy + dz * dz));
                    }
                    if (best < 60) {
                        var trk = Sable.HELPER.getTrackingOrVehicleSubLevel(pl);
                        dev.antme08.planetaryexpansion.Diag.info("[Naves] jugador {} al viajar el grupo: a {} bloques de la caja de las naves, sobre una nave={}, sentado={}",
                                pl.getName().getString(), String.format("%.1f", best), trk != null, pl.getVehicle() != null);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return magnets == 0 && carried == 0 && loaded == 0 ? base : group;
    }

    private static boolean restingFailed;

    /**
     * Las naves (vehículos, bloques con física…) que van encima o dentro de esta, y la que la lleva a ella si es ella la
     * que va encima de otra: se tocan (las cajas, con medio bloque de margen), la pequeña tiene el centro sobre la planta
     * de la grande y no está por debajo de ella. "Pequeña" y "grande" por el tamaño de la caja.
     */
    private static Set<SubLevel> resting(Level level, SubLevel s) {
        Set<SubLevel> out = new LinkedHashSet<>();
        var box = s.boundingBox();
        if (box == null) return out;
        double m = 0.6;
        var search = new dev.ryanhcode.sable.companion.math.BoundingBox3d(new net.minecraft.world.phys.AABB(
                box.minX() - m, box.minY() - m, box.minZ() - m, box.maxX() + m, box.maxY() + m, box.maxZ() + m));
        for (SubLevel other : Sable.HELPER.getAllIntersecting(level, search)) {
            if (other == null || other == s || other.isRemoved() || other.getLevel() != level) continue;
            var ob = other.boundingBox();
            if (ob == null) continue;
            double vs = volume(box), vo = volume(ob);
            if (vo < vs ? carries(box, ob, m) : vo > vs && carries(ob, box, m)) out.add(other);
        }
        return out;
    }

    private static double volume(dev.ryanhcode.sable.companion.math.BoundingBox3dc b) {
        return Math.max(0, b.maxX() - b.minX()) * Math.max(0, b.maxY() - b.minY()) * Math.max(0, b.maxZ() - b.minZ());
    }

    /** ¿La caja grande {@code big} lleva a la pequeña {@code small}? */
    private static boolean carries(dev.ryanhcode.sable.companion.math.BoundingBox3dc big,
                                   dev.ryanhcode.sable.companion.math.BoundingBox3dc small, double m) {
        if (!small.intersects(big.minX() - m, big.minY() - m, big.minZ() - m, big.maxX() + m, big.maxY() + m, big.maxZ() + m))
            return false;
        double cx = (small.minX() + small.maxX()) / 2, cy = (small.minY() + small.maxY()) / 2, cz = (small.minZ() + small.maxZ()) / 2;
        return cx >= big.minX() && cx <= big.maxX() && cz >= big.minZ() && cz <= big.maxZ() && cy >= big.minY();
    }

    /** Naves unidas por pares de imanes de Simulated que se están atrayendo (en las dos direcciones). */
    @SuppressWarnings("unchecked")
    private static Map<SubLevel, Set<SubLevel>> magnetPairs(Level level) throws ReflectiveOperationException {
        Map<SubLevel, Set<SubLevel>> out = new HashMap<>();
        if (magnetsFailed) return out;
        if (magnetMapField == null) {
            Class<?> be;
            try {
                be = Class.forName("dev.simulated_team.simulated.content.blocks.redstone_magnet.RedstoneMagnetBlockEntity");
            } catch (ClassNotFoundException e) {
                magnetsFailed = true;   // sin Simulated
                return out;
            }
            magnetMapField = be.getField("GLOBAL_REDSTONE_MAGNET_MAP");
            Class<?> map = Class.forName("dev.simulated_team.simulated.content.blocks.redstone_magnet.MagnetMap");
            pairMapField = map.getField("pairMap");
            Class<?> pair = Class.forName("dev.simulated_team.simulated.content.blocks.redstone_magnet.MagnetPair");
            pos1Field = pair.getDeclaredField("blockPos1");
            pos2Field = pair.getDeclaredField("blockPos2");
            aliveField = pair.getField("alive");
            pos1Field.setAccessible(true);
            pos2Field.setAccessible(true);
        }
        Object magnetMap = magnetMapField.get(null);
        if (magnetMap == null) return out;
        Map<Object, Map<Object, Object>> byLevel = (Map<Object, Map<Object, Object>>) pairMapField.get(magnetMap);
        Map<Object, Object> pairs = byLevel == null ? null : byLevel.get(level);
        if (pairs == null) return out;
        for (Object p : pairs.values()) {
            if (p == null || !aliveField.getBoolean(p)) continue;
            SubLevel a = containing(level, (BlockPos) pos1Field.get(p));
            SubLevel b = containing(level, (BlockPos) pos2Field.get(p));
            if (a == null || b == null || a == b) continue;   // imán contra el mundo, o dentro de la misma nave
            out.computeIfAbsent(a, k -> new LinkedHashSet<>()).add(b);
            out.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(a);
        }
        return out;
    }

    private static SubLevel containing(Level level, BlockPos pos) {
        if (pos == null) return null;
        SubLevelAccess s = Sable.HELPER.getContaining(level, (Vec3i) pos);
        return s instanceof SubLevel sub && !sub.isRemoved() ? sub : null;
    }

    // ---------------------------------------------------------------- patas sueltas de Let It Walk

    /*
     * Cuando un caminante de Let It Walk pierde su núcleo (o se arma solo con patas), sus patas quedan "sueltas": las
     * piezas se mantienen unidas con articulaciones físicas que Let It Walk guarda aparte, en los datos de la dimensión
     * ("let_it_walk_remnants": por nave que las lleva, el núcleo y las patas, con el mismo formato que en el núcleo). Al
     * cambiar de dimensión, esos datos se quedaban en la dimensión de antes y en la nueva nadie volvía a unir las
     * piezas: llegaban separadas. Ahora viajan con la nave (y sus piezas viajan en el grupo).
     */

    static java.lang.ref.WeakReference<net.minecraft.server.level.ServerLevel> lastSource;
    static java.lang.ref.WeakReference<Object> remnantsMoved;
    static boolean remnantsFailed;
    static java.lang.reflect.Method remnantsGet, remnantsRelease;
    private static Field remnantsEntries;

    /** Al guardar una nave para el viaje: de qué dimensión sale. */
    public static void noteSource(dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot plot) {
        try {
            if (plot.getSubLevel().getLevel() instanceof net.minecraft.server.level.ServerLevel l)
                lastSource = new java.lang.ref.WeakReference<>(l);
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    static Map<UUID, CompoundTag> remnants(net.minecraft.server.level.ServerLevel level) throws ReflectiveOperationException {
        if (remnantsGet == null) {
            Class<?> r = Class.forName("dev.letitwalk.walker.WalkerRemnants");
            remnantsGet = r.getDeclaredMethod("get", net.minecraft.server.level.ServerLevel.class);
            remnantsGet.setAccessible(true);
            remnantsEntries = r.getDeclaredField("entries");
            remnantsEntries.setAccessible(true);
            try {
                remnantsRelease = r.getDeclaredMethod("releaseRagdoll", UUID.class);
                remnantsRelease.setAccessible(true);
            } catch (NoSuchMethodException ignored) {
            }
        }
        Object data = remnantsGet.invoke(null, level);
        return data == null ? null : (Map<UUID, CompoundTag>) remnantsEntries.get(data);
    }

    static void dirty(net.minecraft.server.level.ServerLevel level) throws ReflectiveOperationException {
        Object data = remnantsGet.invoke(null, level);
        if (data instanceof net.minecraft.world.level.saveddata.SavedData sd) sd.setDirty();
    }

    /** Las piezas de las patas sueltas que lleva esta nave (para que viajen en el grupo). */
    private static Set<SubLevel> remnantPieces(Level level, SubLevel hull) {
        Set<SubLevel> out = new LinkedHashSet<>();
        if (remnantsFailed || !(level instanceof net.minecraft.server.level.ServerLevel sl)) return out;
        try {
            if (!net.neoforged.fml.ModList.get().isLoaded("let_it_walk")) return out;
            Map<UUID, CompoundTag> all = remnants(sl);
            CompoundTag data = all == null ? null : all.get(hull.getUniqueId());
            if (data == null) return out;
            Set<UUID> ids = new LinkedHashSet<>();
            ListTag legs = data.getList("legs", Tag.TAG_COMPOUND);
            for (int i = 0; i < legs.size(); i++) {
                CompoundTag leg = legs.getCompound(i);
                if (leg.contains("built", Tag.TAG_COMPOUND)) leg = leg.getCompound("built");
                ListTag segs = leg.getList("segments", Tag.TAG_COMPOUND);
                for (int j = 0; j < segs.size(); j++) if (segs.getCompound(j).hasUUID("id")) ids.add(segs.getCompound(j).getUUID("id"));
                ListTag joints = leg.getList("joints", Tag.TAG_COMPOUND);
                for (int j = 0; j < joints.size(); j++) {
                    CompoundTag jt = joints.getCompound(j);
                    if (jt.hasUUID("parent")) ids.add(jt.getUUID("parent"));
                    if (jt.hasUUID("child")) ids.add(jt.getUUID("child"));
                }
            }
            var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level);
            for (UUID id : ids) {
                if (container.getSubLevel(id) instanceof SubLevel piece && !piece.isRemoved()) out.add(piece);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }
}
