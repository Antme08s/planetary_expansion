package dev.antme08.planetaryexpansion.transporter;

import dev.antme08.planetaryexpansion.DeepSeasOxygenCompat;
import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.egg.DimensionalSable;
import dev.egg.registries.BlockEntityAccessor;
import dev.egg.registries.BlockEntityRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Parte de {@link ShipGroups} que usa la API antigua de Dimensional Sable (paquete {@code dev.egg}, la que Cosmonautics
 * trae dentro hasta la 26.12.310): arreglos de las uniones de otros mods al llegar, ids de las naves en los datos de los
 * bloques y patas sueltas de Let It Walk. Solo se usa si esa API existe ({@link DimensionalSableCompat#LEGACY}); con
 * Dimensional Sable 1.1.0 no se carga nunca.
 */
public final class ShipGroupsLegacy {
    private ShipGroupsLegacy() {}

    // ---------------------------------------------------------------- referencias en los datos de los bloques

    /**
     * Arreglo de una unión: el bloque guarda la id de la otra nave en {@code idKey} y, en {@code posKeys}, posiciones de
     * bloques de esa nave (en sus coordenadas). Al llegar, la id pasa a ser la nueva y las posiciones se mueven con ella.
     * Si la otra nave no viaja en el grupo no se toca nada.
     */
    private static final class Link extends BlockEntityAccessor {
        private final String idKey;
        private final String[] posKeys;

        Link(String idKey, String... posKeys) {
            this.idKey = idKey;
            this.posKeys = posKeys;
        }

        @Override
        public CompoundTag modifyNBT(BlockEntityRegistry.BlockEntityInfo info) {
            CompoundTag tag = info.tag();
            try {
                if (tag != null && tag.hasUUID(idKey)) {
                    var to = info.moveInfo().oldToNewSubLevelMap().get(tag.getUUID(idKey));
                    if (to != null && to.first() != null) {
                        tag.putUUID(idKey, to.first());
                        Vec3i d = to.second();
                        if (d != null) for (String k : posKeys) offset(tag, k, d);
                    }
                }
            } catch (Throwable t) {
                PlanetaryExpansion.LOGGER.warn("[Naves] No se pudo arreglar la unión {} de {}", idKey, tag == null ? "?" : tag.getString("id"), t);
            }
            return tag;
        }
    }

    /** Mueve una posición guardada como lista de 3 enteros (lo normal), número largo o {X,Y,Z}. */
    private static void offset(CompoundTag tag, String key, Vec3i d) {
        if (!tag.contains(key)) return;
        Tag t = tag.get(key);
        if (t instanceof IntArrayTag arr && arr.getAsIntArray().length == 3) {
            int[] v = arr.getAsIntArray();
            tag.putIntArray(key, new int[]{v[0] + d.getX(), v[1] + d.getY(), v[2] + d.getZ()});
        } else if (t instanceof LongTag l) {
            tag.putLong(key, BlockPos.of(l.getAsLong()).offset(d).asLong());
        } else if (t instanceof CompoundTag c && c.contains("X") && c.contains("Y") && c.contains("Z")) {
            c.putInt("X", c.getInt("X") + d.getX());
            c.putInt("Y", c.getInt("Y") + d.getY());
            c.putInt("Z", c.getInt("Z") + d.getZ());
        }
    }

    /** Para una lista o compuesto anidado con pares {idKey, posKey} (p. ej. los enganches de la tirolesa). */
    private static final class NestedLink extends BlockEntityAccessor {
        private final String idKey, posKey;

        NestedLink(String idKey, String posKey) {
            this.idKey = idKey;
            this.posKey = posKey;
        }

        @Override
        public CompoundTag modifyNBT(BlockEntityRegistry.BlockEntityInfo info) {
            CompoundTag tag = info.tag();
            try {
                walk(tag, info.moveInfo().oldToNewSubLevelMap(), 0);
            } catch (Throwable ignored) {
            }
            return tag;
        }

        private void walk(Tag t, HashMap<UUID, DimensionalSable.Pair<UUID, Vec3i>> map, int depth) {
            if (depth > 12) return;
            if (t instanceof CompoundTag c) {
                if (c.hasUUID(idKey)) {
                    var to = map.get(c.getUUID(idKey));
                    if (to != null && to.first() != null) {
                        c.putUUID(idKey, to.first());
                        if (to.second() != null) offset(c, posKey, to.second());
                    }
                }
                for (String k : c.getAllKeys()) walk(c.get(k), map, depth + 1);
            } else if (t instanceof ListTag l) {
                for (Tag e : l) walk(e, map, depth + 1);
            }
        }
    }

    /**
     * Let It Walk: el núcleo del caminante guarda cada pata ("legs"; la construcción de cada una en "built"), con sus articulaciones: id de la pieza padre y de
     * la hija y el punto de la unión en las coordenadas de cada una ("pp" en la padre, "cp" en la hija, como ppx/ppy/ppz),
     * y el punto del pie ("footPlot") en la última pieza. Sin mover esos puntos, al llegar las uniones se rehacen en
     * otro sitio y la pata se rompe en piezas.
     */
    private static Vec3i delta(HashMap<UUID, DimensionalSable.Pair<UUID, Vec3i>> map, CompoundTag tag, String key) {
        if (!tag.hasUUID(key)) return null;
        var to = map.get(tag.getUUID(key));
        return to == null ? null : to.second();
    }

    private static void offsetVec(CompoundTag tag, String key, Vec3i d) {
        if (d == null || !tag.contains(key + "x")) return;
        tag.putDouble(key + "x", tag.getDouble(key + "x") + d.getX());
        tag.putDouble(key + "y", tag.getDouble(key + "y") + d.getY());
        tag.putDouble(key + "z", tag.getDouble(key + "z") + d.getZ());
    }

    /** Mueve los puntos guardados de las patas de Let It Walk (lista "legs") con las piezas que viajan. */
    static void moveLegs(ListTag legs, HashMap<UUID, DimensionalSable.Pair<UUID, Vec3i>> map) {
        for (int i = 0; i < legs.size(); i++) {
            CompoundTag runtime = legs.getCompound(i);
            // v53: cada pata guarda su estado de marcha y, dentro, en "built", cómo está construida
            CompoundTag leg = runtime.contains("built", Tag.TAG_COMPOUND) ? runtime.getCompound("built") : runtime;
            // los puntos de apoyo del pie son del mundo de antes (otra dimensión, otro sitio): se olvidan y
            // el caminante vuelve a buscar apoyo al llegar, como recién armado (sin ellos quedan en 0,0,0)
            if (leg != runtime) {
                for (String k : new String[]{"a", "f", "t"})
                    for (String c : new String[]{"x", "y", "z"}) runtime.remove(k + c);
                runtime.putBoolean("grounded", false);
                runtime.putBoolean("swing", false);
            }
            ListTag joints = leg.getList("joints", Tag.TAG_COMPOUND);
            for (int j = 0; j < joints.size(); j++) {
                CompoundTag joint = joints.getCompound(j);
                offsetVec(joint, "pp", delta(map, joint, "parent"));
                offsetVec(joint, "cp", delta(map, joint, "child"));
            }
            ListTag segs = leg.getList("segments", Tag.TAG_COMPOUND);
            if (!segs.isEmpty()) offsetVec(leg, "footPlot", delta(map, segs.getCompound(segs.size() - 1), "id"));
        }
    }

    private static final class WalkerCore extends BlockEntityAccessor {
        @Override
        public CompoundTag modifyNBT(BlockEntityRegistry.BlockEntityInfo info) {
            CompoundTag tag = info.tag();
            try {
                moveLegs(tag.getList("legs", Tag.TAG_COMPOUND), info.moveInfo().oldToNewSubLevelMap());
            } catch (Throwable t) {
                PlanetaryExpansion.LOGGER.warn("[Naves] No se pudieron arreglar las patas del caminante de Let It Walk", t);
            }
            return tag;
        }

    }

    private static void link(String modid, String block, String idKey, String... posKeys) {
        BlockEntityRegistry.PublishCustomFixer(modid, block, new Link(idKey, posKeys));
    }

    /** Arreglos de las uniones de otros mods (los de Create y Simulated ya los trae Cosmonautics). */
    public static void registerFixers() {
        try {
            // Gadgets & Gizmos (createthrusters)
            String gg = "createthrusters";
            link(gg, "ship_coupler", "PartnerSubLevelId", "PartnerPosition");
            link(gg, "claw", "GrabbedSubLevelId", "GrabbedPos");
            link(gg, "scissor_piston", "MountedSubLevel", "MountedLocalPos");
            link(gg, "scissor_piston_arm", "ParentSubLevelId", "ParentPos");
            link(gg, "scissor_piston_link", "ParentSubLevelId", "ParentPos");
            link(gg, "physics_gantry_carriage", "AttachedShaftSubLevelId", "AttachedShaftPos");
            link(gg, "thruster_bearing_link", "ParentSubLevelId", "ParentPos");
            link(gg, "thruster_bearing_link", "ThrusterParentSubLevelId", "ThrusterParentPos");
            link(gg, "aileron_bearing", "MountedSubLevel", "MountedLocalPos");
            link(gg, "aileron_bearing_link", "ParentSubLevelId", "ParentPos");
            link(gg, "vector_bearing", "MountedSubLevel", "MountedLocalPos");
            link(gg, "vector_bearing_link", "ParentSubLevelId", "ParentPos");
            link(gg, "entity_launcher_anchor", "TargetKnotSubLevel", "TargetKnotPos");
            BlockEntityRegistry.PublishCustomFixer(gg, "powered_zipline", new NestedLink("SubLevelId", "BlockPos"));
            // Absolute Kinematics
            String ak = "absolute_kinematics";
            link(ak, "hinge", "SubLevelID", "JointPlate");
            link(ak, "ball_joint", "SubLevelID", "JointPlate");
            link(ak, "hinge_leaf", "ParentSubLevelId", "ParentPos");
            link(ak, "ball_joint_plate", "ParentSubLevelId", "ParentPos");
            // Aeronautics Utility Objects (junta universal, cabeza hidráulica)
            String tl = "aeronautics_utility_objects";
            link(tl, "universal_joint", "LinkedSubLevel", "LinkedPos");
            link(tl, "hydraulic_connection_head", "LinkedSubLevel", "LinkedPos");
            link(tl, "hydraulic_connection_head", "HingeSubLevel", "HingeLinkPos");
            link(tl, "hydraulic_connection_head", "HingeParentSubLevel", "HingeOwnerPos");
            // Let It Walk (las ids de las piezas las cambia remapIds después)
            BlockEntityRegistry.PublishCustomFixer("let_it_walk", "walker_core", new WalkerCore());
        } catch (Throwable t) {
            PlanetaryExpansion.LOGGER.warn("[Naves] No se pudieron registrar los arreglos de uniones entre naves", t);
        }
    }

    /**
     * Después de todos los arreglos: cualquier id de una nave que viajó, guardada en los datos del bloque (como UUID o
     * como texto), pasa a la id nueva. Las posiciones no se tocan aquí (no se sabe a qué nave pertenecen).
     */
    public static void remapIds(CompoundTag tag, BlockEntityRegistry.MoveInfo info) {
        if (tag == null || info == null) return;
        remapIds(tag, info.oldToNewSubLevelMap());
    }

    static void remapIds(CompoundTag tag, HashMap<UUID, DimensionalSable.Pair<UUID, Vec3i>> map) {
        if (tag == null) return;
        if (map == null || map.isEmpty()) return;
        if (net.neoforged.fml.ModList.get().isLoaded("create_submarine")) DeepSeasOxygenCompat.noteTransfer(map);
        try {
            Map<UUID, UUID> ids = new HashMap<>();
            map.forEach((k, v) -> {
                if (k != null && v != null && v.first() != null) ids.put(k, v.first());
            });
            remap(tag, ids, 0);
        } catch (Throwable ignored) {
        }
    }

    private static void remap(Tag t, Map<UUID, UUID> ids, int depth) {
        if (depth > 16) return;
        if (t instanceof CompoundTag c) {
            for (String k : c.getAllKeys().toArray(new String[0])) {
                Tag v = c.get(k);
                if (v instanceof IntArrayTag arr && arr.size() == 4) {
                    UUID to = ids.get(NbtUtils.loadUUID(arr));
                    if (to != null) c.putUUID(k, to);
                } else if (v instanceof StringTag s && s.getAsString().length() == 36) {
                    UUID to = parse(s.getAsString(), ids);
                    if (to != null) c.putString(k, to.toString());
                } else {
                    remap(v, ids, depth + 1);
                }
            }
        } else if (t instanceof ListTag l) {
            for (int i = 0; i < l.size(); i++) {
                Tag v = l.get(i);
                if (v instanceof IntArrayTag arr && arr.size() == 4) {
                    UUID to = ids.get(NbtUtils.loadUUID(arr));
                    if (to != null) l.set(i, NbtUtils.createUUID(to));
                } else if (v instanceof StringTag s && s.getAsString().length() == 36) {
                    UUID to = parse(s.getAsString(), ids);
                    if (to != null) l.set(i, StringTag.valueOf(to.toString()));
                } else {
                    remap(v, ids, depth + 1);
                }
            }
        }
    }

    private static UUID parse(String s, Map<UUID, UUID> ids) {
        try {
            return ids.get(UUID.fromString(s));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Al cargar la primera nave del viaje en la dimensión nueva: pasa allí las patas sueltas de las naves del viaje. */
    public static void moveRemnants(dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot plot, BlockEntityRegistry.MoveInfo info) {
        if (ShipGroups.remnantsFailed || info == null) return;
        var map = info.oldToNewSubLevelMap();
        if (map == null || map.isEmpty() || (ShipGroups.remnantsMoved != null && ShipGroups.remnantsMoved.get() == map)) return;
        ShipGroups.remnantsMoved = new java.lang.ref.WeakReference<>(map);
        try {
            if (!net.neoforged.fml.ModList.get().isLoaded("let_it_walk")) {
                ShipGroups.remnantsFailed = true;
                return;
            }
            var src = ShipGroups.lastSource == null ? null : ShipGroups.lastSource.get();
            if (src == null || !(plot.getSubLevel().getLevel() instanceof net.minecraft.server.level.ServerLevel dst)) return;
            Map<UUID, CompoundTag> from = ShipGroups.remnants(src), to = ShipGroups.remnants(dst);
            if (from == null || to == null) return;
            int moved = 0;
            for (UUID hull : new ArrayList<>(from.keySet())) {
                var pair = map.get(hull);
                if (pair == null || pair.first() == null) continue;
                CompoundTag data = from.remove(hull).copy();
                if (data.contains("core", Tag.TAG_LONG) && pair.second() != null)
                    data.putLong("core", BlockPos.of(data.getLong("core")).offset(pair.second()).asLong());
                moveLegs(data.getList("legs", Tag.TAG_COMPOUND), map);
                remapIds(data, map);
                to.put(pair.first(), data);
                if (ShipGroups.remnantsRelease != null) {
                    try {
                        ShipGroups.remnantsRelease.invoke(null, hull);
                    } catch (Throwable ignored) {
                    }
                }
                moved++;
            }
            if (moved > 0) {
                ShipGroups.dirty(src);
                ShipGroups.dirty(dst);
                PlanetaryExpansion.LOGGER.info("[Naves] Patas sueltas de Let It Walk que viajan con su nave: {}", moved);
            }
        } catch (Throwable t) {
            ShipGroups.remnantsFailed = true;
            PlanetaryExpansion.LOGGER.warn("[Naves] No se pudieron pasar las patas sueltas de Let It Walk a la nueva dimensión", t);
        }
    }

}
