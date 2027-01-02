package com.mtfamiliars.client;

import com.mtfamiliars.client.od.OdClient;
import com.mtfamiliars.client.od.OdFlowScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** The "Od" button on the inventory screen and the small Mana Leak HUD line. */
public final class OdUi {
    private static Button inventoryButton;

    private OdUi() {}

    static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof InventoryScreen inv) || !com.mtfamiliars.client.od.OdClient.serverEnabled) {
            return;
        }
        inventoryButton = Button.builder(Component.translatable("gui.mahou_familiars.od_button"),
                        b -> Minecraft.getInstance().setScreen(new OdFlowScreen()))
                .bounds(inv.getGuiLeft() + 179, inv.getGuiTop() + 4, 26, 18)
                .tooltip(Tooltip.create(Component.translatable("gui.mahou_familiars.od_button.tooltip")))
                .build();
        event.addListener(inventoryButton);
    }

    /** The recipe book moves the inventory sideways; keep the button attached to it. */
    static void onScreenRender(ScreenEvent.Render.Pre event) {
        if (inventoryButton != null && event.getScreen() instanceof InventoryScreen inv) {
            inventoryButton.setX(inv.getGuiLeft() + 179);
            inventoryButton.setY(inv.getGuiTop() + 4);
        }
    }

    static void renderHud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || !OdClient.leaking() || com.mtfamiliars.client.od.LeakDetector.radius() <= 0) return;
        Component text = Component.translatable("gui.mahou_familiars.leak_hud", (int) com.mtfamiliars.client.od.LeakDetector.radius(),
                com.mtfamiliars.client.od.LeakDetector.count());
        g.drawString(mc.font, text, (g.guiWidth() - mc.font.width(text)) / 2, 4, 0xFFD49BFF, true);
    }
}
