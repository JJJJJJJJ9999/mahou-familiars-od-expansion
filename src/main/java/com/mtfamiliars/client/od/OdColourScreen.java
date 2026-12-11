package com.mtfamiliars.client.od;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Pick your aura colour: 16 presets, or any hue and brightness. Flat fills only. */
public class OdColourScreen extends Screen {
    private static final int W = 232;
    private static final int H = 168;
    private static final int SW = 22;
    private static final int[] PRESETS = {
            0x8C40FF, 0xAA33FF, 0xFF33CC, 0xFF77AA, 0xFF3333, 0xB0102A, 0xFF8C1A, 0xFFC94C,
            0xFFF04D, 0x9CFF33, 0x33CC55, 0x26D9C0, 0x33E0FF, 0x4FA8FF, 0x3355FF, 0xF2F2FF
    };

    private final Screen parent;
    private int left;
    private int top;
    private int colour = OdClient.colour;
    private float hue;
    private float bright;
    private Slider hueSlider;
    private Slider brightSlider;

    public OdColourScreen(Screen parent) {
        super(Component.translatable("gui.mahou_familiars.aura_colour"));
        this.parent = parent;
        float[] hsv = toHsv(colour);
        hue = hsv[0];
        bright = hsv[2];
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        hueSlider = addRenderableWidget(new Slider(left + 10, top + 84, W - 20, "gui.mahou_familiars.aura_hue", hue));
        brightSlider = addRenderableWidget(new Slider(left + 10, top + 104, W - 20, "gui.mahou_familiars.aura_brightness", bright));
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> {
            OdClient.sendColour(colour);
            Minecraft.getInstance().setScreen(parent);
        }).bounds(left + 10, top + H - 28, (W - 24) / 2, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> Minecraft.getInstance().setScreen(parent))
                .bounds(left + 14 + (W - 24) / 2, top + H - 28, (W - 24) / 2, 20).build());
    }

    private static float[] toHsv(int rgb) {
        float r = ((rgb >> 16) & 255) / 255f;
        float g = ((rgb >> 8) & 255) / 255f;
        float b = (rgb & 255) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h = 0;
        if (d > 0) {
            if (max == r) h = ((g - b) / d) % 6f;
            else if (max == g) h = (b - r) / d + 2f;
            else h = (r - g) / d + 4f;
            h /= 6f;
            if (h < 0) h += 1f;
        }
        return new float[]{h, max == 0 ? 0 : d / max, max};
    }

    private void fromSliders() {
        colour = Mth.hsvToRgb(hue, 0.8f, Math.max(0.15f, bright)) & 0xFFFFFF;
    }

    private int swatchX(int i) {
        return left + 10 + (i % 8) * (SW + 5);
    }

    private int swatchY(int i) {
        return top + 26 + (i / 8) * (SW + 5);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = 0; i < PRESETS.length; i++) {
            int x = swatchX(i);
            int y = swatchY(i);
            if (mx >= x && mx < x + SW && my >= y && my < y + SW) {
                colour = PRESETS[i];
                float[] hsv = toHsv(colour);
                hue = hsv[0];
                bright = hsv[2];
                hueSlider.show(hue);
                brightSlider.show(bright);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void drawPanel(GuiGraphics g) {
        g.fill(left - 2, top - 2, left + W + 2, top + H + 2, 0xFFC9A44C);
        g.fill(left - 1, top - 1, left + W + 1, top + H + 1, 0xFF3A2352);
        g.fill(left, top, left + W, top + H, 0xF0160D22);
        g.drawString(font, title, left + 8, top + 8, 0xFFE9DDF7, false);
        // preview
        g.fill(left + W - 50, top + 5, left + W - 8, top + 19, 0xFFC9A44C);
        g.fill(left + W - 49, top + 6, left + W - 9, top + 18, 0xFF000000 | colour);
        for (int i = 0; i < PRESETS.length; i++) {
            int x = swatchX(i);
            int y = swatchY(i);
            boolean sel = PRESETS[i] == colour;
            g.fill(x - 1, y - 1, x + SW + 1, y + SW + 1, sel ? 0xFFFFE9A8 : 0xFF3A2352);
            g.fill(x, y, x + SW, y + SW, 0xFF000000 | PRESETS[i]);
        }
        g.drawString(font, Component.translatable("gui.mahou_familiars.aura_colour.hint"), left + 10, top + 126, 0xFF9C8DB0, false);
    }

    // plain dim fill instead of the menu blur (FPS)
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x88000000);
        drawPanel(g);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class Slider extends AbstractSliderButton {
        private final String key;

        Slider(int x, int y, int w, String key, double value) {
            super(x, y, w, 16, Component.empty(), value);
            this.key = key;
            updateMessage();
        }

        void show(double v) {
            this.value = v;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable(key, (int) Math.round(value * 100)));
        }

        @Override
        protected void applyValue() {
            if (this == hueSlider) hue = (float) value;
            else bright = (float) value;
            fromSliders();
        }
    }
}
