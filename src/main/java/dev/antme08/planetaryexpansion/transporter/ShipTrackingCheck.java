package dev.antme08.planetaryexpansion.transporter;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.reflect.Field;
import java.util.Set;

/**
 * 1.0.5.3 (diagnóstico): las criaturas de una nave rápida dejaban de verse. Cada segundo, mientras alguna nave se mueve,
 * se mira si el servidor le sigue enviando cada criatura de una nave cercana al jugador (si no, el juego la borra y no
 * se puede ver). Se anota cuando una criatura a menos de 64 bloques del jugador no se le está enviando.
 */
@EventBusSubscriber(modid = PlanetaryExpansion.MODID)
public final class ShipTrackingCheck {
    private ShipTrackingCheck() {}

    private static Field entityMapField, seenByField;
    private static boolean failed;
    private static int logs, summaries, listLogs;

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (!dev.antme08.planetaryexpansion.Diag.on() || failed || event.getServer().getTickCount() % 20 != 11) return;
        try {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                if (level.players().isEmpty()) continue;
                Object chunkMap = level.getChunkSource().chunkMap;
                if (entityMapField == null) {
                    entityMapField = chunkMap.getClass().getDeclaredField("entityMap");
                    entityMapField.setAccessible(true);
                }
                Object entityMap = entityMapField.get(chunkMap);
                int checked = 0, missing = 0;
                double fastest = 0;
                for (Entity e : level.getAllEntities()) {
                    if (!(e instanceof Mob mob)) continue;
                    // Las criaturas que Sable lleva de pie en una nave siguen en coordenadas del mundo (no dentro de la nave):
                    // se mira la nave que las lleva, y si no, la nave en cuyas coordenadas están.
                    SubLevel ship = null;
                    boolean inPlot = false;
                    try {
                        var t = Sable.HELPER.getTrackingSubLevel(e);
                        if (t == null) t = Sable.HELPER.getLastTrackingSubLevel(e);
                        if (t instanceof SubLevel s) ship = s;
                        var c = Sable.HELPER.getContaining(level, e.position());
                        if (c instanceof SubLevel s2) { inPlot = true; if (ship == null) ship = s2; }
                    } catch (Throwable t) {
                        ship = null;
                    }
                    if (ship == null || ship.isRemoved()) continue;
                    double speed = ship.logicalPose().position().distance(ship.lastPose().position());
                    fastest = Math.max(fastest, speed);
                    Vec3 world = inPlot ? ship.logicalPose().transformPosition(e.position()) : e.position();
                    for (ServerPlayer p : level.players()) {
                        double d = p.position().distanceTo(world);
                        if (d > 96) continue;
                        checked++;
                        Object tracked = ((it.unimi.dsi.fastutil.ints.Int2ObjectMap<?>) entityMap).get(mob.getId());
                        boolean seen = false;
                        if (tracked != null) {
                            if (seenByField == null) {
                                seenByField = tracked.getClass().getDeclaredField("seenBy");
                                seenByField.setAccessible(true);
                            }
                            seen = ((Set<?>) seenByField.get(tracked)).contains(p.connection);
                        }
                        if (listLogs < 400 && event.getServer().getTickCount() % 100 == 11) {
                            listLogs++;
                            dev.antme08.planetaryexpansion.Diag.info("[Visible] {} ({}): nave {} a {} bloques/tick, a {} bloques del jugador, mundo {}, en coordenadas de la nave={}, se le envía={}",
                                    mob.getType().builtInRegistryHolder().key().location(), mob.getUUID().toString().substring(0, 4),
                                    ship.getUniqueId().toString().substring(0, 8), String.format("%.2f", speed), String.format("%.0f", d),
                                    String.format("%.1f/%.1f/%.1f", world.x, world.y, world.z), inPlot, seen);
                        }
                        if (!seen) {
                            missing++;
                            if (logs++ < 120) dev.antme08.planetaryexpansion.Diag.info("[Visible] el servidor NO le envía {} ({}) a {} (a {} bloques, nave a {} bloques/tick, en el registro de seguimiento={})",
                                    mob.getType().builtInRegistryHolder().key().location(), mob.getUUID().toString().substring(0, 4), p.getName().getString(),
                                    String.format("%.0f", d), String.format("%.2f", speed), tracked != null);
                        }
                    }
                }
                if (checked > 0 && fastest >= 0.3 && summaries++ < 200)
                    dev.antme08.planetaryexpansion.Diag.info("[Visible] servidor {}: {} criaturas de naves cerca del jugador, {} sin enviarse (nave más rápida a {} bloques/tick)",
                            level.dimension().location(), checked, missing, String.format("%.2f", fastest));
            }
        } catch (Throwable t) {
            failed = true;
            PlanetaryExpansion.LOGGER.warn("[Visible] No se pudo comprobar qué criaturas de las naves envía el servidor", t);
        }
    }
}
