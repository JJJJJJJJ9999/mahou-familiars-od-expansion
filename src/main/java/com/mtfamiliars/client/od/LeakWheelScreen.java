package com.mtfamiliars.client.od;

import com.mtfamiliars.client.Keybinds;
import com.mtfamiliars.od.LeakMode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Hold Y: pick how your Od looks from the outside. Point the mouse at an option and let go of Y (or click it).
 * Drawn with flat fills only, so it costs next to nothing to render.
 */
public class LeakWheelScreen extends Screen {
    private static final int BOX_W = 170;
    private static final int BOX_H = 34;
    /** Options around the centre: left, top, right. */
    private static final LeakMode[] ORDER = {LeakMode.NONE, LeakMode.CONTAINED, LeakMode.LEAK};
    private static final double[] ANGLES = {Math.PI, -Math.PI / 2, 0};
    private static final int RADIUS = 100;

    private int cx;
    private int cy;
    private LeakMode hovered;

    public LeakWheelScreen() {
        super(Component.translatable("gui.mahou_familiars.leak_wheel"));
    }

    @Override
    protected void init() {
        cx = width / 2;
        cy = height / 2;
        hovered = null;
    }

    private int boxX(int i) {
        return cx + (int) (Math.cos(ANGLES[i]) * RADIUS) - BOX_W / 2;
    }

    private int boxY(int i) {
        return cy + (int) (Math.sin(ANGLES[i]) * RADIUS) - BOX_H / 2;
    }

    private LeakMode pick(double mx, double my) {
        double dx = mx - cx;
        double dy = my - cy;
        if (dx * dx + dy * dy < 18 * 18) return null;
        double a = Math.atan2(dy, dx);
        LeakMode best = null;
        double bestDiff = Double.MAX_VALUE;
        for (int i = 0; i < ORDER.length; i++) {
            double d = Math.abs(Math.atan2(Math.sin(a - ANGLES[i]), Math.cos(a - ANGLES[i])));
            if (d < bestDiff) {
                bestDiff = d;
                best = ORDER[i];
            }
        }
        return best;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x66000000);
        hovered = pick(mouseX, mouseY);
        g.fill(cx - 3, cy - 3, cx + 3, cy + 3, 0xFFC9A44C);
        for (int i = 0; i < ORDER.length; i++) {
            LeakMode m = ORDER[i];
            int x = boxX(i);
            int y = boxY(i);
            boolean sel = m == hovered;
            boolean cur = m == OdClient.mode;
            g.fill(x - 1, y - 1, x + BOX_W + 1, y + BOX_H + 1, sel ? 0xFFC9A44C : (cur ? 0xFFB070FF : 0xFF3A2352));
            g.fill(x, y, x + BOX_W, y + BOX_H, sel ? 0xF0351F4D : 0xE0160D22);
            Component name = Component.translatable(m.langKey());
            g.drawString(font, name, x + (BOX_W - font.width(name)) / 2, y + 6, sel ? 0xFFFFE9A8 : 0xFFE9DDF7, false);
            Component desc = Component.translatable(m.langKey() + ".short");
            g.drawString(font, desc, x + (BOX_W - font.width(desc)) / 2, y + 20, 0xFF9C8DB0, false);
        }
        Component hint = Component.translatable("gui.mahou_familiars.leak_wheel.hint");
        g.drawString(font, hint, cx - font.width(hint) / 2, cy + RADIUS + 10, 0xFF9C8DB0, false);
    }

    private void choose(LeakMode m) {
        if (m != null && (m != OdClient.mode || !OdClient.flow)) OdClient.sendMode(m);
        onClose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        LeakMode m = pick(mx, my);
        if (m != null) {
            choose(m);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (Keybinds.OD_WHEEL.matches(keyCode, scanCode)) {
            choose(hovered);
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
