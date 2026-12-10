package dev.antme08.planetaryexpansion.client;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.devce.rocketnautics.content.items.JetpackItem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

/**
 * Dos barras en el icono de las pecheras de los trajes (1.0.5): naranja = lava (vuelo) y celeste = oxígeno (casco), como la
 * barra de durabilidad pero una por depósito, para ver lo que queda sin pasar el ratón por encima. Se dibujan siempre (vacías
 * se ven como el fondo negro). Las pecheras ya no muestran la barra de Cosmonautics (era naranja pero medía el oxígeno).
 */
public final class SuitTankBars {
    private static final int OXYGEN = 0xFF55CCFF;
    private static final int LAVA = 0xFFFF8A1E;

    private SuitTankBars() {}

    public static void register(RegisterItemDecorationsEvent event) {
        int n = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof JetpackItem && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(PlanetaryExpansion.MODID)) {
                event.register(item, SuitTankBars::render);
                n++;
            }
        }
        PlanetaryExpansion.LOGGER.info("[Armaduras] barras de lava y oxígeno en {} pecheras", n);
    }

    private static boolean render(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        try {
            IFluidHandlerItem h = stack.getCapability(Capabilities.FluidHandler.ITEM);
            if (h == null || h.getTanks() < 2) return false;
            int row = 13;
            bar(g, x, y + row, h.getFluidInTank(1).getAmount(), h.getTankCapacity(1), OXYGEN);
            bar(g, x, y + row - 2, h.getFluidInTank(0).getAmount(), h.getTankCapacity(0), LAVA);
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    private static void bar(GuiGraphics g, int x, int y, int amount, int capacity, int color) {
        int w = capacity <= 0 || amount <= 0 ? 0 : Math.max(1, Math.min(13, Math.round(13f * amount / capacity)));
        g.fill(RenderType.guiOverlay(), x + 2, y, x + 15, y + 2, 200, 0xFF000000);   // z 200 como la barra de vanilla: si no, el objeto la tapa en la barra rápida
        if (w > 0) g.fill(RenderType.guiOverlay(), x + 2, y, x + 2 + w, y + 1, 200, color);
    }
}
