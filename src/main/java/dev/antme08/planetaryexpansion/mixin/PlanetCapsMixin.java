package dev.antme08.planetaryexpansion.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.antme08.planetaryexpansion.client.PlanetCapsRender;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tapas propias en los planetas con bandas (1.0.5), ver {@link PlanetCapsRender}.
 *
 * <p>{@code renderPlanet} llama varias veces a {@code renderCubeOrSphere} (cuerpo, plasma de la estrella, atmósfera, nubes);
 * solo la primera es el cuerpo con la textura del planeta. Justo antes de esa primera llamada se arma una marca si el planeta
 * usa atlas, y {@code renderCubeOrSphere} la consume y dibuja con las tres partes de la imagen en vez de la imagen entera.
 */
@Mixin(value = DeepSpaceHandler.class, remap = false)
public abstract class PlanetCapsMixin {
    private static boolean planetaryExpansion$armed;

    @Inject(method = "renderPlanet", remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, ordinal = 0,
                    target = "Ldev/devce/rocketnautics/client/DeepSpaceHandler;renderCubeOrSphere(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;FFFFFFFZ)V"))
    private static void planetaryExpansion$armCaps(CubePlanet planet, Vector3D pos, PoseStack poseStack, AbsoluteDate date,
                                                   float a, float b, CallbackInfoReturnable<Boolean> cir) {
        planetaryExpansion$armed = PlanetCapsRender.ATLAS.contains(planet.frame().getName());
    }

    @Inject(method = "renderPlanet", remap = false, require = 0, at = @At("RETURN"))
    private static void planetaryExpansion$disarmCaps(CubePlanet planet, Vector3D pos, PoseStack poseStack, AbsoluteDate date,
                                                      float a, float b, CallbackInfoReturnable<Boolean> cir) {
        planetaryExpansion$armed = false;
    }

    @Inject(method = "renderCubeOrSphere", remap = false, require = 0, cancellable = true, at = @At("HEAD"))
    private static void planetaryExpansion$drawCaps(VertexConsumer consumer, Matrix4f pose, float scale, float uOff, float vOff,
                                                    float r, float g, float b, float a, boolean sphere, CallbackInfo ci) {
        if (!planetaryExpansion$armed) return;
        planetaryExpansion$armed = false;
        if (PlanetCapsRender.draw(consumer, pose, scale, uOff, vOff, r, g, b, a, sphere)) ci.cancel();
    }
}
