package dev.antme08.planetaryexpansion.client;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.ryanhcode.sable.Sable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.lang.reflect.Method;

/**
 * 1.0.5.2: con la nave a mucha velocidad las criaturas que van en ella dejaban de verse (se oían, y en el servidor seguían
 * en su sitio: el censo las daba siempre dentro de la nave) y no volvían a verse hasta que la nave frenaba. Sospechoso:
 * Entity Culling, que deja de dibujar (y, con "tickCulling", de mover) las entidades que cree tapadas, mirando desde la
 * cámara con un hilo aparte que va por detrás; con una nave que se mueve muy deprisa, las criaturas de la nave quedan
 * "tapadas" en sus cálculos. Aquí, cada tick, a las criaturas que van en una nave cerca del jugador se les pide a Entity
 * Culling que las deje visibles (lo mismo que hace él con las que acaban de verse), y se anota cuándo las tenía ocultas.
 */
@EventBusSubscriber(modid = PlanetaryExpansion.MODID, value = Dist.CLIENT)
public final class ShipMobVisibility {
    private ShipMobVisibility() {}

    private static Boolean present;
    private static Class<?> cullable;
    private static Method isCulled, setTimeout, isOutOfCamera;
    private static boolean failed;
    private static int logs, summaries;

    /**
     * Va en una nave: Sable la lleva de pie (las que van de pie siguen en coordenadas del mundo), está en coordenadas de
     * una nave, o está dentro (o a 3 bloques) de la caja de alguna nave.
     */
    private static boolean onShip(Minecraft mc, Entity e) {
        if (Sable.HELPER.getTrackingSubLevel(e) != null || Sable.HELPER.getLastTrackingSubLevel(e) != null) return true;
        if (Sable.HELPER.getContaining(mc.level, e.position()) != null) return true;
        var c = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(mc.level);
        if (c == null) return false;
        for (var s : c.getAllSubLevels()) {
            var b = s.boundingBox();
            if (e.getX() >= b.minX() - 3 && e.getX() <= b.maxX() + 3 && e.getY() >= b.minY() - 3 && e.getY() <= b.maxY() + 3
                    && e.getZ() >= b.minZ() - 3 && e.getZ() <= b.maxZ() + 3) return true;
        }
        return false;
    }

    private static int listLogs;

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (failed) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        try {
            if (present == null) {
                present = ModList.get().isLoaded("entityculling");
                if (present) {
                    cullable = Class.forName("dev.tr7zw.entityculling.access.Cullable");
                    isCulled = cullable.getMethod("isCulled");
                    setTimeout = cullable.getMethod("setTimeout");
                    isOutOfCamera = cullable.getMethod("isOutOfCamera");
                    PlanetaryExpansion.LOGGER.info("[Visible] Entity Culling está instalado: las criaturas que van en naves se mantendrán visibles");
                }
            }
            int onShips = 0, culled = 0, outOfCam = 0;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (!(e instanceof LivingEntity) || e instanceof Player) continue;
                if (!onShip(mc, e)) continue;   // no va en una nave
                onShips++;
                if (!present || !cullable.isInstance(e)) continue;
                boolean c = (Boolean) isCulled.invoke(e);
                boolean o = (Boolean) isOutOfCamera.invoke(e);
                if (c) culled++;
                if (o) outOfCam++;
                if (c && logs < 40) {
                    logs++;
                    dev.antme08.planetaryexpansion.Diag.info("[Visible] Entity Culling tenía oculta a {} ({}) en una nave (fuera de cámara={}): se vuelve a mostrar",
                            e.getType().builtInRegistryHolder().key().location(), e.getId(), o);
                }
                setTimeout.invoke(e);
                if (mc.player.tickCount % 100 == 0 && listLogs < 300) {
                    listLogs++;
                    dev.antme08.planetaryexpansion.Diag.info("[Visible] cliente: {} ({}) a {} bloques, oculta={}, fuera de cámara={}",
                            e.getType().builtInRegistryHolder().key().location(), e.getId(), String.format("%.0f", e.distanceTo(mc.player)), c, o);
                }
            }
            if (onShips > 0 && mc.player.tickCount % 100 == 0 && summaries < 60) {
                summaries++;
                dev.antme08.planetaryexpansion.Diag.info("[Visible] cliente: {} criaturas en naves que el juego conoce; ocultas por Entity Culling={}, fuera de cámara={}",
                        onShips, culled, outOfCam);
            }
        } catch (Throwable t) {
            failed = true;
            PlanetaryExpansion.LOGGER.warn("[Visible] No se pudo comprobar la visibilidad de las criaturas de las naves", t);
        }
    }
}
