package dev.antme08.planetaryexpansion.transporter;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Diagnóstico 1.0.5.2: mientras alguna nave va a más de 0,3 bloques por tick, cada segundo anota cuántas criaturas
 * van dentro de naves, cuántas están apoyadas, y cuáles están CERCA de una nave pero fuera de ella y sin que Sable las
 * lleve (las que se van a perder), con su distancia, su aire y su posición respecto a la nave. También anota a los jugadores.
 */
@EventBusSubscriber(modid = PlanetaryExpansion.MODID)
public final class ShipCensus {
    private ShipCensus() {}

    private static int lines;
    private static boolean failed;

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (!dev.antme08.planetaryexpansion.Diag.on() || failed || event.getServer().getTickCount() % 20 != 3 || lines > 600) return;
        try {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                if (level.players().isEmpty() && !(SubLevelContainer.getContainer(level) != null)) continue;
                var ships = SubLevelContainer.getContainer(level).getAllSubLevels();
                if (ships.isEmpty()) continue;
                SubLevel fast = null;
                double fastSpeed = 0;
                for (SubLevel s : ships) {
                    if (s.isRemoved()) continue;
                    double sp = s.logicalPose().position().distance(s.lastPose().position());
                    if (sp > fastSpeed) { fastSpeed = sp; fast = s; }
                }
                if (fast == null || fastSpeed < 0.3) continue;
                int inPlot = 0, tracked = 0, lost = 0, fish = 0;
                StringBuilder lostList = new StringBuilder();
                for (Entity e : level.getAllEntities()) {
                    boolean isMob = e instanceof Mob, isPlayer = e instanceof Player;
                    if (!isMob && !isPlayer) continue;
                    boolean plot = Sable.HELPER.getContaining(level, e.position()) != null;
                    boolean trk = Sable.HELPER.getTrackingSubLevel(e) != null;
                    if (isMob) {
                        if (e instanceof WaterAnimal) fish++;
                        if (plot) inPlot++;
                        if (trk) tracked++;
                    }
                    if (!plot && !trk) {
                        // cerca de alguna nave (caja de la nave agrandada 40 bloques) pero sin que la lleve nadie
                        for (SubLevel s : ships) {
                            if (s.isRemoved()) continue;
                            var b = s.boundingBox();
                            if (e.getX() < b.minX() - 40 || e.getX() > b.maxX() + 40 || e.getY() < b.minY() - 40 || e.getY() > b.maxY() + 40
                                    || e.getZ() < b.minZ() - 40 || e.getZ() > b.maxZ() + 40) continue;
                            if (isMob) lost++;
                            if (lostList.length() < 600 && (isMob || isPlayer)) {
                                var l = s.logicalPose().transformPositionInverse(e.position());
                                lostList.append(String.format("%n    %s (%s) a %.1f bloques de la caja, sitio en la nave %.1f/%.1f/%.1f, aire %d, apoyado=%s",
                                        e.getType().builtInRegistryHolder().key().location(), e.getUUID().toString().substring(0, 4),
                                        Math.max(0, Math.max(Math.max(b.minX() - e.getX(), e.getX() - b.maxX()), Math.max(Math.max(b.minY() - e.getY(), e.getY() - b.maxY()),
                                                Math.max(b.minZ() - e.getZ(), e.getZ() - b.maxZ())))), l.x, l.y, l.z,
                                        e instanceof net.minecraft.world.entity.LivingEntity le ? le.getAirSupply() : -1, e.onGround()));
                            }
                            break;
                        }
                    }
                }
                lines++;
                dev.antme08.planetaryexpansion.Diag.info("[Censo] {}: nave más rápida a {} bloques/tick; criaturas en cajas de nave={}, apoyadas={}, peces={}, cerca de una nave sin que la lleve nadie={}{}",
                        level.dimension().location(), String.format("%.2f", fastSpeed), inPlot, tracked, fish, lost, lostList);
            }
        } catch (Throwable t) {
            failed = true;
            PlanetaryExpansion.LOGGER.warn("[Censo] No se pudo hacer el censo de criaturas en naves", t);
        }
    }
}
