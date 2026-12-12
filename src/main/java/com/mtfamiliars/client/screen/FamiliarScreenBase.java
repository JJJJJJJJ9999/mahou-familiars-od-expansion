package com.mtfamiliars.client.screen;

import com.mtfamiliars.client.ClientFamiliarData;
import com.mtfamiliars.client.Keybinds;
import com.mtfamiliars.familiar.FamiliarAction;
import com.mtfamiliars.network.Network;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Shared panel look + helpers for the familiar inventory and the control panel. */
public abstract class FamiliarScreenBase extends Screen {
    protected static final int PANEL_W = 236;
    protected static final int PANEL_H = 224;
    protected static final int GOLD = 0xFFC9A44C;
    protected static final int TEXT = 0xFFE9DDF7;
    protected static final int MUTED = 0xFF9C8DB0;

    protected int left;
    protected int top;
    private int seenVersion = -1;

    protected FamiliarScreenBase(Component title) {
        super(title);
    }

    @Override
    protected void init() {
        left = (width - PANEL_W) / 2;
        top = (height - PANEL_H) / 2;
        seenVersion = ClientFamiliarData.version;
        buildWidgets();
    }

    protected abstract void buildWidgets();

    protected abstract void drawForeground(GuiGraphics g, int mouseX, int mouseY);

    @Override
    public void tick() {
        super.tick();
        if (seenVersion != ClientFamiliarData.version) rebuildWidgets();
    }

    // 1.21.1: Screen#render already draws the (blurred) background, so the panel goes in renderBackground.
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x88000000); // plain dim instead of the menu blur: much cheaper
        drawPanel(g);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        drawForeground(g, mouseX, mouseY);
    }

    protected void drawPanel(GuiGraphics g) {
        g.fill(left - 3, top - 3, left + PANEL_W + 3, top + PANEL_H + 3, 0xFF1A0F26);
        g.fill(left - 2, top - 2, left + PANEL_W + 2, top + PANEL_H + 2, GOLD);
        g.fill(left - 1, top - 1, left + PANEL_W + 1, top + PANEL_H + 1, 0xFF3A2352);
        g.fill(left, top, left + PANEL_W, top + PANEL_H, 0xF0160D22);
        // title band
        g.fill(left, top, left + PANEL_W, top + 20, 0xFF24153A);
        g.fill(left, top + 20, left + PANEL_W, top + 21, GOLD);
    }

    protected Button button(Component label, int x, int y, int w, Button.OnPress onPress) {
        return addRenderableWidget(Button.builder(label, onPress).bounds(x, y, w, 20).build());
    }

    protected static void send(FamiliarAction action, @Nullable UUID record) {
        Network.sendAction(action, record);
    }

    protected void centered(GuiGraphics g, Component text, int y, int color) {
        g.drawString(font, text, left + (PANEL_W - font.width(text)) / 2, y, color, false);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (Keybinds.OPEN_INVENTORY.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
