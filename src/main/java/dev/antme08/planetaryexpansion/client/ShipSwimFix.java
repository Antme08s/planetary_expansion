package dev.antme08.planetaryexpansion.client;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.ryanhcode.sable.Sable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 1.0.5.3: en el agua de una nave (sobre todo con la nave en el aire) el jugador no podía nadar hacia arriba: al pulsar
 * espacio en el fondo saltaba como en tierra firme y volvía a caer. El juego decide si nadar o saltar según la altura del
 * agua que calcula en su sitio ("fluidHeight", con la que se compara el umbral de 0,4); en una nave esa altura la calcula
 * Sable con su propio código. Aquí se anota cada medio segundo lo que calcula el juego (para ver cuál de los números es
 * el que falla) y, si tiene los ojos bajo el agua y el juego cree que el agua es muy poca (altura menor que el umbral), se
 * le da el mismo impulso hacia arriba que daría nadando (0,04 por tick).
 */
@EventBusSubscriber(modid = PlanetaryExpansion.MODID, value = Dist.CLIENT)
public final class ShipSwimFix {
    private ShipSwimFix() {}

    /** Desactivado: el fallo era de las botas del traje (hundían como botas de buzo), ver SuitBootsNoSinkMixin. */
    private static final boolean PUSH = false;
    private static int logs;
    private static int fixed;
    private static boolean failed;
    private static int burst, burstsDone;
    private static double lastY;

    private static int preLogs;

    /** Diagnóstico: lo que "ve" el juego al empezar el tick (antes de decidir si salta o nada). */
    @SubscribeEvent
    public static void onClientTickPre(ClientTickEvent.Pre event) {
        if (!dev.antme08.planetaryexpansion.Diag.on() || failed || preLogs >= 40) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.isPaused() || p.isSpectator() || p.input == null || !p.input.jumping) return;
        try {
            if (!p.isEyeInFluid(FluidTags.WATER) && !p.isInWater()) return;
            if (Sable.HELPER.getTrackingSubLevel(p) == null && Sable.HELPER.getLastTrackingSubLevel(p) == null) return;
            preLogs++;
            dev.antme08.planetaryexpansion.Diag.info("[Nadar] inicio de tick: enAgua={}, alturaAgua={}, apoyado={}, vel.y={} ",
                    p.isInWater(), String.format("%.2f", p.getFluidHeight(FluidTags.WATER)), p.onGround(), String.format("%.3f", p.getDeltaMovement().y));
        } catch (Throwable t) {
            failed = true;
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (failed) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.isPaused() || p.isSpectator() || p.getAbilities().flying) return;
        try {
            boolean eyeWater = p.isEyeInFluid(FluidTags.WATER);
            if (!eyeWater && !p.isInWater()) {
                dev.antme08.planetaryexpansion.transporter.SwimTrace.watched = null;
                return;
            }
            boolean jumping = p.input != null && p.input.jumping;
            double h = p.getFluidHeight(FluidTags.WATER);
            double threshold = p.getFluidJumpThreshold();
            boolean onShip = Sable.HELPER.getTrackingSubLevel(p) != null || Sable.HELPER.getLastTrackingSubLevel(p) != null;
            dev.antme08.planetaryexpansion.transporter.SwimTrace.watched = (jumping && onShip && dev.antme08.planetaryexpansion.Diag.on()) ? p : null;
            if (jumping && onShip && logs < 150 && p.tickCount % 10 == 0) {
                logs++;
                Vec3 dm = p.getDeltaMovement();
                dev.antme08.planetaryexpansion.Diag.info("[Nadar] cliente: espacio pulsado en el agua de una nave: ojosBajoAgua={}, enAgua={}, alturaAgua={}, umbral={}, apoyado={}, vel.y={}, tickCount={}",
                        eyeWater, p.isInWater(), String.format("%.2f", h), threshold, p.onGround(), String.format("%.2f", dm.y), p.tickCount);
            }
            // Ráfaga tick a tick (60 ticks tras empezar a pulsar espacio en el agua de una nave): qué hace la velocidad vertical
            if (onShip) {
                if (jumping && burst == 0 && burstsDone < 12) { burst = 60; burstsDone++; lastY = p.getY(); }
                if (burst > 0) {
                    burst--;
                    Vec3 dm = p.getDeltaMovement();
                    double dy = p.getY() - lastY;
                    lastY = p.getY();
                    dev.antme08.planetaryexpansion.Diag.info("[Nadar] tick {}: espacio={}, vel.y={}, cambio de y={}, alturaAgua={}, ojosBajoAgua={}, apoyado={}, gravedad={}, nadando={}, noGravity={}, flotando={}",
                            60 - burst, jumping, String.format("%.3f", dm.y), String.format("%.3f", dy), String.format("%.2f", h), eyeWater, p.onGround(),
                            String.format("%.4f", p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY)), p.isSwimming(), p.isNoGravity(), p.getAbilities().mayfly);
                }
            }
            // Sale de los registros: al pulsar espacio en el agua de una nave el juego, al decidir si nadar o saltar, no ve agua
            // (por eso da el salto de tierra de 0,42 y no el empujón de nado de 0,04) aunque unas décimas después sí la vea.
            // Aquí, ya con la altura del agua bien calculada, se le da el empujón de nado a mano.
            // 1.0.5.3: en el fondo del agua de una nave que se mueve, Sable lo mantiene "apoyado" en el suelo de la nave y el
            // pequeño impulso de nadar (0,04) no lo despega: se quedaba pegado al fondo pulsando espacio. Solo en ese caso
            // (apoyado, con los ojos bajo el agua, sin subir) se le da un impulso para despegarse; luego nada como siempre.
            if (jumping && onShip && eyeWater && p.onGround() && p.getDeltaMovement().y < 0.05) {
                Vec3 dm0 = p.getDeltaMovement();
                p.setDeltaMovement(dm0.x, 0.12, dm0.z);
                if (fixed++ < 12) dev.antme08.planetaryexpansion.Diag.info("[Nadar] cliente: pegado al fondo del agua de la nave pulsando espacio: se le despega (vel.y {} -> 0.12)",
                        String.format("%.2f", dm0.y));
            }
            if (PUSH && jumping && onShip && p.isInWater() && h > threshold) {
                Vec3 dm = p.getDeltaMovement();
                double target = eyeWater ? 0.2 : 0.12;
                if (dm.y < target) p.setDeltaMovement(dm.x, target, dm.z);
                if (fixed++ < 8) dev.antme08.planetaryexpansion.Diag.info("[Nadar] cliente: empujón de nado a mano (vel.y {} -> {}, alturaAgua={}, apoyado={})",
                        String.format("%.2f", dm.y), String.format("%.2f", target), String.format("%.2f", h), p.onGround());
            }
        } catch (Throwable t) {
            failed = true;
            PlanetaryExpansion.LOGGER.warn("[Nadar] No se pudo comprobar la natación en las naves", t);
        }
    }
}
