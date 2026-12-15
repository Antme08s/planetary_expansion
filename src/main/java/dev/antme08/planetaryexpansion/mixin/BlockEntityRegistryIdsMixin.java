package dev.antme08.planetaryexpansion.mixin;

import dev.antme08.planetaryexpansion.transporter.ShipGroupsLegacy;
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
    /** Posiciones (3 enteros) que había en los datos antes de los arreglos, por nombre: para saber cuál movió alguien. */
    @Unique
    private static final ThreadLocal<java.util.Map<String, int[]>> planetaryExpansion$positions = new ThreadLocal<>();
    /**
     * Bloques de Create guardados DENTRO de los datos de otro bloque (los "extra kinetics" de Simulated, p. ej. el
     * engranaje del rodamiento giratorio: clave "SwivelCog"): nombre de la clave -> su "Source" de antes.
     */
    @Unique
    private static final ThreadLocal<java.util.Map<String, int[]>> planetaryExpansion$nested = new ThreadLocal<>();

    @Inject(method = "modifyNBT", at = @At("HEAD"), require = 0)
    private static void planetaryExpansion$rememberSource(BlockEntityRegistry.BlockEntityInfo info, CallbackInfoReturnable<CompoundTag> cir) {
        try {
            CompoundTag tag = info == null ? null : info.tag();
            java.util.Map<String, int[]> nested = new java.util.HashMap<>();
            if (tag != null) {
                for (String k : tag.getAllKeys()) {
                    if (!tag.contains(k, Tag.TAG_COMPOUND)) continue;
                    CompoundTag c = tag.getCompound(k);
                    if (c.contains("Speed") && c.contains("Source", Tag.TAG_INT_ARRAY) && c.getIntArray("Source").length == 3) {
                        nested.put(k, c.getIntArray("Source").clone());
                    }
                }
            }
            if (nested.isEmpty()) planetaryExpansion$nested.remove(); else planetaryExpansion$nested.set(nested);
            boolean kinetic = tag != null && tag.contains("Speed") && tag.contains("Source", Tag.TAG_INT_ARRAY);
            planetaryExpansion$source.set(kinetic ? tag.getIntArray("Source").clone() : null);
            if (kinetic) {
                java.util.Map<String, int[]> pos = new java.util.HashMap<>();
                for (String k : tag.getAllKeys()) {
                    if (!k.equals("Source") && tag.contains(k, Tag.TAG_INT_ARRAY) && tag.getIntArray(k).length == 3) {
                        pos.put(k, tag.getIntArray(k).clone());
                    }
                }
                planetaryExpansion$positions.set(pos);
            } else {
                planetaryExpansion$positions.remove();
            }
        } catch (Throwable t) {
            planetaryExpansion$source.remove();
            planetaryExpansion$positions.remove();
            planetaryExpansion$nested.remove();
        }
    }

    @Inject(method = "modifyNBT", at = @At("RETURN"), require = 0)
    private static void planetaryExpansion$remapIds(BlockEntityRegistry.BlockEntityInfo info, CallbackInfoReturnable<CompoundTag> cir) {
        CompoundTag tag = cir.getReturnValue();
        try {
            int[] before = planetaryExpansion$source.get();
            java.util.Map<String, int[]> positions = planetaryExpansion$positions.get();
            java.util.Map<String, int[]> nested = planetaryExpansion$nested.get();
            planetaryExpansion$source.remove();
            planetaryExpansion$positions.remove();
            planetaryExpansion$nested.remove();
            if (nested != null && tag != null && info != null && info.moveInfo() != null) {
                // Bloque de Create dentro de otro (dentro de la misma nave): su fuente se mueve con esta nave.
                var own = info.moveInfo().oldToNewSubLevelMap().get(info.oldSubLevelID());
                if (own != null && own.second() != null) {
                    var d = own.second();
                    for (var e : nested.entrySet()) {
                        if (!tag.contains(e.getKey(), Tag.TAG_COMPOUND)) continue;
                        CompoundTag c = tag.getCompound(e.getKey());
                        int[] was = e.getValue();
                        if (c.contains("Source", Tag.TAG_INT_ARRAY) && Arrays.equals(was, c.getIntArray("Source"))) {
                            c.putIntArray("Source", new int[]{was[0] + d.getX(), was[1] + d.getY(), was[2] + d.getZ()});
                        }
                    }
                }
            }
            if (before != null && before.length == 3 && tag != null && info != null && info.moveInfo() != null
                    && Arrays.equals(before, tag.getIntArray("Source"))) {
                // Bloques de enlace entre dos naves (p. ej. el del rodamiento giratorio de Simulated): su fuente es
                // la pieza de la OTRA nave, que ya guardan en otra posición (ParentPos…) y que su arreglo movió con
                // la nave de esa pieza. La fuente la sigue, no se mueve con la nave propia.
                if (positions != null) {
                    for (var e : positions.entrySet()) {
                        int[] was = e.getValue();
                        if (!Arrays.equals(was, before) || !tag.contains(e.getKey(), Tag.TAG_INT_ARRAY)) continue;
                        int[] now = tag.getIntArray(e.getKey());
                        if (now.length == 3 && !Arrays.equals(now, was)) {
                            tag.putIntArray("Source", now.clone());
                            ShipGroupsLegacy.remapIds(tag, info.moveInfo());
                            return;
                        }
                    }
                }
                var own = info.moveInfo().oldToNewSubLevelMap().get(info.oldSubLevelID());
                if (own != null && own.second() != null) {
                    var d = own.second();
                    tag.putIntArray("Source", new int[]{before[0] + d.getX(), before[1] + d.getY(), before[2] + d.getZ()});
                }
            }
        } catch (Throwable ignored) {
        }
        ShipGroupsLegacy.remapIds(tag, info == null ? null : info.moveInfo());
    }
}
