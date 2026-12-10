package dev.antme08.planetaryexpansion.oxygen;

import com.maxenonyme.createsubmarine.CreateSubmarine;
import com.maxenonyme.createsubmarine.submarine.block.entity.OxygeneDiffuserBlockEntity;
import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.devce.rocketnautics.api.orbit.AtmosphereFlags;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Difusor de oxígeno y oxigenador creativo de Create Deep Seas en zonas cerradas SIN física (1.0.5).
 *
 * <p>Deep Seas solo calcula el aire dentro de naves de Sable. Aquí esos dos bloques, puestos en el suelo de un planeta
 * (bloques normales del mundo), hacen lo mismo que el distribuidor de oxígeno del mod: la habitación cerrada que los
 * rodea se puede respirar y protege de las tormentas. Si están dentro de una nave de Sable no se tocan (los gestiona
 * Deep Seas). Diferencias con el distribuidor ({@link OxygenDetector}), que es la versión mejorada:
 * <ul>
 *   <li><b>Difusor</b>: como en Deep Seas necesita señal de redstone y oxígeno en su depósito (1000 mB); gasta 50 mB por
 *       segundo sea cual sea la habitación y solo cubre habitaciones de hasta {@link Kind#DIFFUSER} 512 bloques de aire.</li>
 *   <li><b>Oxigenador creativo</b>: sin redstone y sin gastar nada; cubre hasta 4096 bloques.</li>
 *   <li><b>Distribuidor</b>: sin redstone, depósito de 4000 mB, gasta 2 + bloques/100 mB por segundo y cubre hasta 4096.</li>
 * </ul>
 * Solo se calculan cuando hay un jugador cerca en un lugar sin aire (bandera "drowning" de Cosmonautics), así que el
 * difusor no gasta oxígeno si nadie lo necesita.
 */
public final class FixedSources {
    private FixedSources() {}

    public enum Kind {
        DIFFUSER(512, 50),
        CREATIVE(OxygenRooms.MAX_CELLS, 0);

        public final int maxCells;
        public final int costPerSecond;

        Kind(int maxCells, int costPerSecond) {
            this.maxCells = maxCells;
            this.costPerSecond = costPerSecond;
        }
    }

    public record Found(BlockPos pos, Kind kind, BlockEntity be) {}

    /** Radio (en chunks) alrededor del jugador donde se buscan fuentes. */
    private static final int CHUNK_RADIUS = 3;
    private static final int RESCAN_EVERY = 5;

    private static final class State {
        OxygenRooms.Room room;
        int since = RESCAN_EVERY;
    }

    private static final Map<ResourceKey<Level>, Map<BlockPos, State>> STATES = new HashMap<>();

    private static Kind kindOf(BlockEntity be) {
        try {
            if (be instanceof OxygeneDiffuserBlockEntity) return Kind.DIFFUSER;
            if (be.getType() == CreateSubmarine.CREATIVE_OXYGENATOR_BE.get()) return Kind.CREATIVE;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean inSubLevel(Level level, BlockPos pos) {
        try {
            return dev.ryanhcode.sable.companion.SableCompanion.INSTANCE.getContaining(level, pos) instanceof dev.ryanhcode.sable.sublevel.SubLevel;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Fuentes de Deep Seas (fuera de naves) en los chunks cargados alrededor de un punto. Vale para servidor y cliente. */
    public static List<Found> find(Level level, BlockPos center) {
        List<Found> out = new ArrayList<>();
        int cx = center.getX() >> 4;
        int cz = center.getZ() >> 4;
        for (int dx = -CHUNK_RADIUS; dx <= CHUNK_RADIUS; dx++) {
            for (int dz = -CHUNK_RADIUS; dz <= CHUNK_RADIUS; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
                if (chunk == null) continue;
                for (BlockEntity be : new ArrayList<>(chunk.getBlockEntities().values())) {
                    if (be.isRemoved()) continue;
                    Kind kind = kindOf(be);
                    if (kind == null || inSubLevel(level, be.getBlockPos())) continue;
                    out.add(new Found(be.getBlockPos().immutable(), kind, be));
                }
            }
        }
        return out;
    }

    /** ¿Está encendida? Difusor: señal de redstone y oxígeno; creativo: siempre. */
    public static boolean active(Level level, Found f) {
        if (f.kind() == Kind.CREATIVE) return true;
        return f.be() instanceof OxygeneDiffuserBlockEntity d && level.hasNeighborSignal(f.pos()) && d.oxygenTank.getFluidAmount() > 0;
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (level.getGameTime() % 20 != 7) return;
        try {
            tick(level);
        } catch (Throwable t) {
            PlanetaryExpansion.LOGGER.error("[Oxígeno] fallo al calcular los difusores de Deep Seas en zonas sin física", t);
        }
    }

    private static void tick(ServerLevel level) {
        Map<BlockPos, Found> sources = new HashMap<>();
        for (ServerPlayer p : level.players()) {
            EnumSet<AtmosphereFlags> flags = RoomAir.rawFlags(p);
            if (flags == null || !flags.contains(AtmosphereFlags.DROWNING)) continue;
            for (Found f : find(level, p.blockPosition())) sources.putIfAbsent(f.pos(), f);
        }
        Map<BlockPos, State> mine = STATES.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        for (Found f : sources.values()) {
            State st = mine.computeIfAbsent(f.pos(), k -> new State());
            if (st.room == null || ++st.since >= RESCAN_EVERY) {
                st.since = 0;
                OxygenRooms.Room room = OxygenRooms.scan(level, f.pos(), f.kind().maxCells);
                if (st.room == null || room.sealed() != st.room.sealed() || room.cells().size() != st.room.cells().size()) {
                    PlanetaryExpansion.LOGGER.info("[Oxígeno] {} de Deep Seas en {} (sin física): habitación {} ({} bloques de aire, máximo {})",
                            f.kind() == Kind.DIFFUSER ? "difusor" : "oxigenador creativo", f.pos(),
                            room.sealed() ? "cerrada" : "abierta", room.cells().size(), f.kind().maxCells);
                }
                st.room = room;
            }
            boolean on = st.room.sealed() && active(level, f);
            if (on && f.kind().costPerSecond > 0 && f.be() instanceof OxygeneDiffuserBlockEntity d) {
                int cost = Math.min(d.oxygenTank.getFluidAmount(), f.kind().costPerSecond);
                d.oxygenTank.drain(cost, IFluidHandler.FluidAction.EXECUTE);
                d.setChanged();
                BlockState bs = level.getBlockState(f.pos());
                level.sendBlockUpdated(f.pos(), bs, bs, 2);
            }
            if (on) {
                OxygenRooms.publish(level, f.pos(), st.room);
                OxygenRooms.markForeign(level, f.pos(), true);
            } else {
                OxygenRooms.unpublish(level, f.pos());
                OxygenRooms.markForeign(level, f.pos(), false);
            }
        }
        mine.entrySet().removeIf(e -> {
            if (sources.containsKey(e.getKey())) return false;
            OxygenRooms.unpublish(level, e.getKey());
            OxygenRooms.markForeign(level, e.getKey(), false);
            return true;
        });
    }
}
