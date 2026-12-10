package dev.antme08.planetaryexpansion.armor;

import dev.devce.rocketnautics.content.items.JetpackItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/**
 * 1.0.5.1: Cosmonautics cambió el constructor de JetpackItem. Hasta la 26.12.310 era (Properties); desde la 26.12.332 es
 * (Properties, ResourceLocation) porque hereda de BaseArmorItem de Create. Las pecheras tienen un constructor para cada
 * versión y aquí se averigua cuál existe (con el compilador se usa un JetpackItem con los dos; ver tools/compat).
 */
public final class JetpackCompat {
    private JetpackCompat() {}

    /** true si el JetpackItem instalado pide una localización de textura en el constructor (Cosmonautics 26.12.332 o más nueva). */
    public static final boolean TEXTURE_CONSTRUCTOR = detect();

    private static boolean detect() {
        try {
            JetpackItem.class.getConstructor(Item.Properties.class, ResourceLocation.class);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }
}
