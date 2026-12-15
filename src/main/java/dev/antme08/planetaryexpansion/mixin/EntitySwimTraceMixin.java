package dev.antme08.planetaryexpansion.mixin;

import dev.antme08.planetaryexpansion.transporter.SwimTrace;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.0.5.2 (diagnóstico): ver {@link SwimTrace}. */
@Mixin(Entity.class)
public abstract class EntitySwimTraceMixin {
    @Shadow public abstract Vec3 getDeltaMovement();

    @Inject(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), require = 0)
    private void planetaryExpansion$traceSwim(Vec3 v, CallbackInfo ci) {
        if (SwimTrace.watched == null || SwimTrace.watched != (Object) this) return;
        try {
            SwimTrace.onSet((Entity) (Object) this, getDeltaMovement(), v);
        } catch (Throwable ignored) {
        }
    }
}
