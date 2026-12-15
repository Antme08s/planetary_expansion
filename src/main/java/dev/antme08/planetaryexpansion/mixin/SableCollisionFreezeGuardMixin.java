package dev.antme08.planetaryexpansion.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 1.0.5.3: al cruzar de dimensión con un grupo de naves, el juego se quedó congelado 43 segundos justo después de que Sable
 * avisara 40 veces "Enormous local sub-level collision bounds, quitting". Para chocar con una nave, Sable recorre uno a uno
 * los bloques de la caja que cubre a la entidad entre la posición anterior de la nave y la actual, pasada a las coordenadas
 * de la nave. Cuando una nave salta muy lejos de golpe (al cambiar de dimensión, o cuando Cosmonautics la recoloca), esa
 * caja mide millones de bloques. Sable solo se rinde por encima de 125 millones de bloques: con una caja algo más pequeña
 * recorre cada bloque, y eso puede tardar decenas de segundos. En un tick normal la caja tiene unos pocos cientos de bloques
 * aunque la nave vaya a varios bloques por tick. Aquí, si la caja pasa de {@link #LIMIT} bloques, se trata como si fuera
 * "enorme": ese tick no se choca con esa nave, que en el siguiente tick ya tiene su posición buena.
 */
@Mixin(targets = "dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision", remap = false)
public abstract class SableCollisionFreezeGuardMixin {
    private static final double LIMIT = 200_000.0;
    private static int planetaryExpansion$logs;

    @WrapOperation(method = "collide", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/companion/math/BoundingBox3d;volume()D", ordinal = 0),
            require = 0)
    private static double planetaryExpansion$capVolume(BoundingBox3d box, Operation<Double> original, @Local(argsOnly = true) Entity entity) {
        double v = original.call(box);
        if (v > LIMIT) {
            if (v <= 1.25e8 && planetaryExpansion$logs++ < 80) {
                dev.antme08.planetaryexpansion.Diag.info("[Naves] {} ({}): caja de choque con una nave de {} bloques (la nave saltó de golpe); se salta este tick para no congelar el juego ({})",
                        entity == null ? "?" : entity.getType().builtInRegistryHolder().key().location(),
                        entity == null ? "?" : (entity.level().isClientSide ? "cliente" : "servidor"),
                        String.format("%.0f", v), Thread.currentThread().getName());
            }
            return Double.MAX_VALUE;
        }
        return v;
    }
}
