package dev.antme08.planetaryexpansion.mixin;

import dev.antme08.planetaryexpansion.oxygen.RoomAir;
import dev.devce.rocketnautics.api.orbit.AtmosphereFlags;
import dev.devce.rocketnautics.content.physics.GlobalSpacePhysicsHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.EnumSet;

/**
 * Dentro de una sala con aire (distribuidor, difusor de Deep Seas sin física, nave con oxígeno) el jugador no tiene la bandera
 * DROWNING de Cosmonautics. Con eso Cosmonautics no le quita el aire, el casco de Create no gasta el depósito del traje (su
 * código, con el mixin de Cosmonautics, gasta aire siempre que la bandera esté puesta y haya una pechera con aire) y el cliente
 * no predice una pérdida de aire que el servidor no tiene. Devuelve una copia: el conjunto original es compartido.
 */
@Mixin(value = GlobalSpacePhysicsHandler.class, remap = false)
public abstract class RoomAirFlagsMixin {

    @Inject(method = "getFlags(Lnet/minecraft/world/entity/LivingEntity;)Ljava/util/EnumSet;", at = @At("RETURN"),
            cancellable = true, require = 0)
    private static void planetaryExpansion$roomAir(LivingEntity entity, CallbackInfoReturnable<EnumSet<AtmosphereFlags>> cir) {
        EnumSet<AtmosphereFlags> flags = cir.getReturnValue();
        if (flags == null || !flags.contains(AtmosphereFlags.DROWNING) || !(entity instanceof Player player) || RoomAir.raw()) return;
        try {
            if (RoomAir.breathable(player)) {
                EnumSet<AtmosphereFlags> copy = EnumSet.copyOf(flags);
                copy.remove(AtmosphereFlags.DROWNING);
                cir.setReturnValue(copy);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Con la pechera con los sistemas encendidos (SYSTEMS_ACTIVE), Cosmonautics da por cierto el temporizador de aire aunque no
     * haya bandera DROWNING, y el casco de Create sigue gastando el depósito del traje. Dentro de una sala con aire no hay
     * temporizador que mostrar ni aire que gastar.
     */
    @Inject(method = "shouldDisplayTimer(Lnet/minecraft/world/entity/player/Player;)Z", at = @At("RETURN"),
            cancellable = true, require = 0)
    private static void planetaryExpansion$roomTimer(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || RoomAir.raw()) return;
        try {
            if (RoomAir.breathable(player)) cir.setReturnValue(false);
        } catch (Throwable ignored) {
        }
    }
}
