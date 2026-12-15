package dev.antme08.planetaryexpansion.transporter;

import com.mojang.serialization.Codec;
import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.antme08.planetaryexpansion.weather.StormConfig;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 1.0.5.3: mantiene cargada la nave que lleva criaturas (o a la que van a llegar tras cruzar de dimensión) aunque no
 * haya ningún jugador cerca. Sin jugador cerca Sable descarga la nave, y con ella a los animales: si el jugador se
 * caía de la nave en una subida rápida, los animales se perdían o se ahogaban fuera. Se hace con los tickets de carga de
 * Sable (los mismos de {@code /sable force-load}). Solo se mantiene mientras la nave se mueve (a más de 0,3 bloques por tick)
 * con criaturas, o mientras faltan criaturas por llegar tras cruzar de dimensión; 10 s después de que se quede quieta se suelta.
 * Se puede apagar con {@code ships.keepLoadedWithCreatures}.
 */
@EventBusSubscriber(modid = PlanetaryExpansion.MODID)
public final class ShipKeeper {
    private ShipKeeper() {}

    private static SubLevelLoadingTicketType<Unit> type;
    private static boolean failed;
    private static int logs;

    private record Held(ServerLevel level, long last) {}

    private static final Map<UUID, Held> HELD = new HashMap<>();
    private static final long RELEASE_AFTER = 200;

    private static SubLevelLoadingTicketType<Unit> type() {
        if (type == null) {
            type = SubLevelLoadingTicketType.create(ResourceLocation.fromNamespaceAndPath(PlanetaryExpansion.MODID, "creatures_aboard"), Unit.CODEC);
        }
        return type;
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (failed || event.getServer().getTickCount() % 20 != 7) return;
        try {
            if (!StormConfig.get(StormConfig.KEEP_LOADED_WITH_CREATURES)) return;
            long now = event.getServer().getTickCount();
            Set<UUID> arriving = ShipSwimmers.arrivingShips();
            Set<UUID> seenNow = new HashSet<>();
            for (ServerLevel level : event.getServer().getAllLevels()) {
                if (!(SubLevelContainer.getContainer(level) instanceof ServerSubLevelContainer container)) continue;
                if (container.getAllSubLevels().isEmpty()) continue;
                Set<UUID> wanted = new HashSet<>(arriving);
                for (Entity e : level.getAllEntities()) {
                    if (!(e instanceof Mob)) continue;
                    var acc = Sable.HELPER.getContaining(level, e.position());
                    if (acc == null) acc = Sable.HELPER.getTrackingSubLevel(e);
                    if (acc == null) continue;
                    // solo mientras la nave se mueve (que es cuando se pierden): quieta y con los animales ya asentados no hace falta
                    if (container.getSubLevel(acc.getUniqueId()) instanceof SubLevel sl && !sl.isRemoved()
                            && sl.logicalPose().position().distance(sl.lastPose().position()) >= 0.3) wanted.add(acc.getUniqueId());
                }
                for (UUID id : wanted) {
                    if (!(container.getSubLevel(id) instanceof ServerSubLevel ship) || ship.isRemoved()) continue;
                    seenNow.add(id);
                    Held h = HELD.get(id);
                    if (h == null) {
                        if (container.addForceLoadTicket(ship, type(), Unit.INSTANCE)) {
                            HELD.put(id, new Held(level, now));
                            if (logs++ < 60) dev.antme08.planetaryexpansion.Diag.info("[Naves] se mantiene cargada la nave {} en {} mientras se mueva con criaturas o le lleguen", id.toString().substring(0, 8), level.dimension().location());
                        }
                    } else {
                        HELD.put(id, new Held(h.level(), now));
                    }
                }
            }
            Iterator<Map.Entry<UUID, Held>> it = HELD.entrySet().iterator();
            while (it.hasNext()) {
                var en = it.next();
                if (seenNow.contains(en.getKey()) || now - en.getValue().last() <= RELEASE_AFTER) continue;
                release(en.getKey(), en.getValue());
                it.remove();
            }
        } catch (Throwable t) {
            failed = true;
            PlanetaryExpansion.LOGGER.warn("[Naves] No se pudo mantener cargadas las naves con criaturas (¿cambió Sable?)", t);
        }
    }

    private static void release(UUID id, Held h) {
        try {
            if (SubLevelContainer.getContainer(h.level()) instanceof ServerSubLevelContainer c && c.getSubLevel(id) instanceof ServerSubLevel ship) {
                c.removeForceLoadTicket(ship, type(), Unit.INSTANCE);
            }
            if (logs++ < 60) dev.antme08.planetaryexpansion.Diag.info("[Naves] se suelta la nave {}: ya está quieta o sin criaturas", id.toString().substring(0, 8));
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        for (var en : HELD.entrySet()) release(en.getKey(), en.getValue());
        HELD.clear();
    }
}
