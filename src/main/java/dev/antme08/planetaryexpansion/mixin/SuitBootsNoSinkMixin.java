package dev.antme08.planetaryexpansion.mixin;

import dev.antme08.planetaryexpansion.armor.CustomSuitPiece;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.0.5.2: las botas de los trajes del mod son "botas ancla" de Cosmonautics, que a su vez son botas de buzo de Create. Las
 * botas de buzo hacen que te hundas en el agua y no puedas nadar hacia arriba (solo saltar desde el fondo). Por eso con el
 * traje puesto no se podía salir nadando del agua (se veía como un fallo del agua de las naves, pero pasaba en cualquier
 * agua). Aquí las botas de los trajes del mod dejan de hundir; el resto de lo que hacen las botas ancla no cambia.
 */
@Mixin(targets = "com.simibubi.create.content.equipment.armor.DivingBootsItem", remap = false)
public abstract class SuitBootsNoSinkMixin {
    @Inject(method = "affects", at = @At("HEAD"), cancellable = true, require = 0)
    private static void planetaryExpansion$suitBootsFloat(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity != null && entity.getItemBySlot(EquipmentSlot.FEET).getItem() instanceof CustomSuitPiece) cir.setReturnValue(false);
    }
}
