package dev.antme08.planetaryexpansion.mixin;

import dev.antme08.planetaryexpansion.transporter.ShipGroups;
import dev.egg.registries.BlockEntityRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

/**
 * 1.0.5: después de los arreglos de datos de Cosmonautics (y los nuestros) para un bloque de una nave que cambia de
 * dimensión:
 * <ul>
 *   <li>las ids de naves del viaje que queden en sus datos pasan a las nuevas (ver {@link ShipGroups#remapIds});</li>
 *   <li>bloques que giran (Create y cualquier mod que use su sistema): guardan dónde está la fuente de su giro
 *   ("Source", posición absoluta en la nave). Cosmonautics solo la mueve para una lista de bloques de Create y
 *   Aeronautics; los demás (el rodamiento giratorio de Simulated, el generador de gravedad, el transportador, bloques
 *   de otros mods…) llegaban apuntando al sitio de antes y, según lo que hubiera allí, dejaban de girar aunque el
 *   engranaje de al lado girase. Si nadie la ha movido, se mueve aquí con la nave.</li>
 * </ul>
 */
@Mixin(value = BlockEntityRegistry.class, remap = false)
public abstract class BlockEntityRegistryIdsMixin {
    @Unique
    private static final ThreadLocal<int[]> planetaryExpansion$source = new ThreadLocal<>();

    @Inject(method = "modifyNBT", at = @At("HEAD"), require = 0)
    private static void planetaryExpansion$rememberSource(BlockEntityRegistry.BlockEntityInfo info, CallbackInfoReturnable<CompoundTag> cir) {
        try {
            CompoundTag tag = info == null ? null : info.tag();
            planetaryExpansion$source.set(tag != null && tag.contains("Speed") && tag.contains("Source", Tag.TAG_INT_ARRAY)
                    ? tag.getIntArray("Source").clone() : null);
        } catch (Throwable t) {
            planetaryExpansion$source.remove();
        }
    }

    @Inject(method = "modifyNBT", at = @At("RETURN"), require = 0)
    private static void planetaryExpansion$remapIds(BlockEntityRegistry.BlockEntityInfo info, CallbackInfoReturnable<CompoundTag> cir) {
        CompoundTag tag = cir.getReturnValue();
        try {
            int[] before = planetaryExpansion$source.get();
            planetaryExpansion$source.remove();
            if (before != null && before.length == 3 && tag != null && info != null && info.moveInfo() != null
                    && Arrays.equals(before, tag.getIntArray("Source"))) {
                var own = info.moveInfo().oldToNewSubLevelMap().get(info.oldSubLevelID());
                if (own != null && own.second() != null) {
                    var d = own.second();
                    tag.putIntArray("Source", new int[]{before[0] + d.getX(), before[1] + d.getY(), before[2] + d.getZ()});
                }
            }
        } catch (Throwable ignored) {
        }
        ShipGroups.remapIds(tag, info == null ? null : info.moveInfo());
    }
}
