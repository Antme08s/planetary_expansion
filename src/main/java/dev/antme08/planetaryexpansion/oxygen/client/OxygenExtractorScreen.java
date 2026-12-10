package dev.antme08.planetaryexpansion.oxygen.client;

import dev.antme08.planetaryexpansion.oxygen.OxygenExtractor;
import dev.antme08.planetaryexpansion.oxygen.OxygenExtractorMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

import java.util.List;

/** Pantalla del extractor de oxígeno, dibujada por código (sin textura propia). */
public class OxygenExtractorScreen extends AbstractContainerScreen<OxygenExtractorMenu> {
    private Button modeButton;

    public OxygenExtractorScreen(OxygenExtractorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = OxygenExtractorMenu.imageHeight(menu.machineSlots());
        this.inventoryLabelY = OxygenExtractorMenu.invY(menu.machineSlots()) - 11;
    }

    public static void register(RegisterMenuScreensEvent event) {
        event.register(OxygenExtractor.MENU.get(), OxygenExtractorScreen::new);
    }

    @Override
    protected void init() {
        super.init();
        int y = OxygenExtractorMenu.infoY(menu.machineSlots());
        modeButton = addRenderableWidget(Button.builder(modeLabel(), b -> {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, OxygenExtractorMenu.BUTTON_TOGGLE_MODE);
            }
        }).bounds(leftPos + 88, topPos + y + 2, 80, 20).build());
    }

    private Component modeLabel() {
        return Component.translatable(menu.water() ? "gui.planetary_expansion.extractor.mode_water" : "gui.planetary_expansion.extractor.mode_oxygen");
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (modeButton != null) modeButton.setMessage(modeLabel());
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos, w = imageWidth, h = imageHeight;
        // panel estilo vanilla
        g.fill(x, y, x + w, y + h, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFFFFFFF);
        g.fill(x + 2, y + 2, x + w - 1, y + h - 1, 0xFF555555);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFFC6C6C6);
        for (var slot : menu.slots) slotBg(g, x + slot.x - 1, y + slot.y - 1);
        // depósito
        int by = y + OxygenExtractorMenu.infoY(menu.machineSlots());
        int bx = x + 8, bw = 72, bh = 12;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xFF373737);
        g.fill(bx, by, bx + bw, by + bh, 0xFF8B8B8B);
        int cap = Math.max(1, menu.capacity());
        int fill = (int) ((long) bw * Math.min(cap, menu.fluid()) / cap);
        g.fill(bx, by, bx + fill, by + bh, menu.water() ? 0xFF3F76E4 : 0xFF5CD0EA);
        // progreso
        int py = by + 16;
        g.fill(bx - 1, py - 1, bx + bw + 1, py + 5, 0xFF373737);
        g.fill(bx, py, bx + bw, py + 4, 0xFF8B8B8B);
        g.fill(bx, py, bx + bw * menu.progressPermille() / 1000, py + 4, 0xFFE0A030);
    }

    private static void slotBg(GuiGraphics g, int sx, int sy) {
        g.fill(sx, sy, sx + 18, sy + 18, 0xFF373737);
        g.fill(sx + 1, sy + 1, sx + 18, sy + 18, 0xFFFFFFFF);
        g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF8B8B8B);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 6, 0x404040, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);
        int by = OxygenExtractorMenu.infoY(menu.machineSlots());
        Component txt = Component.translatable("gui.planetary_expansion.extractor.tank", menu.fluid(), menu.capacity());
        g.drawString(font, txt, 10, by + 2, 0xFFFFFF, true);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        int by = topPos + OxygenExtractorMenu.infoY(menu.machineSlots());
        if (mouseX >= leftPos + 8 && mouseX < leftPos + 80 && mouseY >= by + 14 && mouseY < by + 22) {
            g.renderTooltip(font, List.of(
                    Component.translatable("gui.planetary_expansion.extractor.blocks", menu.blocks()).getVisualOrderText(),
                    Component.translatable("gui.planetary_expansion.extractor.units", menu.units()).getVisualOrderText()),
                    mouseX, mouseY);
        }
    }
}
