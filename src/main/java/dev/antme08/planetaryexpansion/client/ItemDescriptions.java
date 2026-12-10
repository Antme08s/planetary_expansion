package dev.antme08.planetaryexpansion.client;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Descripción de máquinas y objetos en su tooltip (1.0.5): qué hacen y qué necesitan para funcionar.
 * Los textos están en los idiomas: "&lt;id de descripción del objeto&gt;.desc", ".desc2" ... (gris, qué hace) y ".needs",
 * ".needs2" ... (dorado, qué requiere). Si un objeto ya muestra ese texto por su cuenta no se repite.
 */
public final class ItemDescriptions {
    private ItemDescriptions() {}

    private static final int MAX_LINES = 8;

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty() || !PlanetaryExpansion.MODID.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())) return;
        String base = stack.getItem().getDescriptionId();
        Language lang = Language.getInstance();
        List<Component> tip = event.getToolTip();
        List<Component> add = new ArrayList<>();
        collect(lang, tip, add, base + ".desc", ChatFormatting.GRAY);
        collect(lang, tip, add, base + ".needs", ChatFormatting.GOLD);
        if (!add.isEmpty()) tip.addAll(Math.min(1, tip.size()), add);
    }

    private static void collect(Language lang, List<Component> tip, List<Component> out, String key, ChatFormatting color) {
        for (int i = 1; i <= MAX_LINES; i++) {
            String k = i == 1 ? key : key + i;
            if (!lang.has(k)) break;
            boolean already = false;
            for (Component c : tip) {
                if (c.getContents() instanceof TranslatableContents t && t.getKey().equals(k)) { already = true; break; }
            }
            if (!already) out.add(Component.translatable(k).withStyle(color));
        }
    }
}
