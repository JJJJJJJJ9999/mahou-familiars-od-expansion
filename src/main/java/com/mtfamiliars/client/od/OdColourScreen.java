package com.mtfamiliars.client.od;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Pick your aura colour: a colour wheel (hue around the edge, richer towards the rim), a brightness slider,
 * a transparency slider, and 16 quick presets.
 */
public class OdColourScreen extends Screen {
    private static final int W = 300;
    private static final int H = 200;
    private static final int WHEEL = 104;       // wheel size on screen
    private static final int TEX = 128;         // wheel texture size
    private static final int SW = 18;
    private static final float MAX_TRANSPARENCY = 0.9f;
    private static final int[] PRESETS = {
            0x8C40FF, 0xAA33FF, 0xFF33CC, 0xFF77AA, 0xFF3333, 0xB0102A, 0xFF8C1A, 0xFFC94C,
            0xFFF04D, 0x9CFF33, 0x33CC55, 0x26D9C0, 0x33E0FF, 0x3355FF, 0xF2F2FF, 0x000000
    };
    private static final ResourceLocation WHEEL_ID = ResourceLocation.fromNamespaceAndPath("mahou_familiars", "dynamic/od_colour_wheel");
    private static DynamicTexture wheelTex;
    private static float wheelBright = -1f;

    private final Screen parent;
    private int left;
    private int top;
    private int colour = OdClient.colour;
    private float hue;
    private float sat;
    private float bright;
    private float transparency;
    private boolean dragging;
    private Slider brightSlider;
    private Slider alphaSlider;

    public OdColourScreen(Screen parent) {
        super(Component.translatable("gui.mahou_familiars.aura_colour"));
        this.parent = parent;
        float[] hsv = toHsv(colour);
        hue = hsv[0];
        sat = hsv[1];
        bright = hsv[2];
        transparency = Math.min(MAX_TRANSPARENCY, 1f - OdClient.alpha / 255f);
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        int sliderY = top + 34 + WHEEL;
        brightSlider = addRenderableWidget(new Slider(left + 10, sliderY, W - 20, bright, true));
        alphaSlider = addRenderableWidget(new Slider(left + 10, sliderY + 20, W - 20, transparency / MAX_TRANSPARENCY, false));
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> {
            OdClient.sendColour(colour, opacity());
            Minecraft.getInstance().setScreen(parent);
        }).bounds(left + 10, top + H - 26, (W - 24) / 2, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> Minecraft.getInstance().setScreen(parent))
                .bounds(left + 14 + (W - 24) / 2, top + H - 26, (W - 24) / 2, 20).build());
    }

    private int opacity() {
        return Math.round((1f - transparency) * 255f);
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

    private void recompute() {
        colour = Mth.hsvToRgb(hue, sat, bright) & 0xFFFFFF; // down to pitch black
    }

    // ------------------------------------------------------------------ wheel

    private int wheelX() {
        return left + 10;
    }

    private int wheelY() {
        return top + 26;
    }

    /** The wheel texture, redrawn only when the brightness changes. */
    private static void ensureWheel(float brightness) {
        if (wheelTex == null) {
            wheelTex = new DynamicTexture(new NativeImage(TEX, TEX, true));
            Minecraft.getInstance().getTextureManager().register(WHEEL_ID, wheelTex);
        }
        if (Math.abs(wheelBright - brightness) < 0.004f) return;
        wheelBright = brightness;
        NativeImage img = wheelTex.getPixels();
        if (img == null) return;
        float c = TEX / 2f, v = Math.max(0.2f, brightness); // stays readable even when you pick black
        for (int y = 0; y < TEX; y++) {
            for (int x = 0; x < TEX; x++) {
                float dx = x + 0.5f - c, dy = y + 0.5f - c;
                float d = (float) Math.sqrt(dx * dx + dy * dy) / c;
                float a = Mth.clamp((1f - d) * c, 0f, 1f); // smooth edge
                float h = (float) (Math.atan2(dy, dx) / (Math.PI * 2));
                if (h < 0) h += 1f;
                int rgb = Mth.hsvToRgb(h, Math.min(1f, d), v);
                int abgr = ((int) (a * 255) << 24) | ((rgb & 0xFF) << 16) | (rgb & 0xFF00) | ((rgb >> 16) & 0xFF);
                img.setPixelRGBA(x, y, abgr);
            }
        }
        wheelTex.upload();
    }

    /** Picks hue and saturation from a point on the wheel (clamped to its rim). */
    private boolean pickWheel(double mx, double my, boolean force) {
        double r = WHEEL / 2.0;
        double dx = mx - (wheelX() + r), dy = my - (wheelY() + r);
        double d = Math.sqrt(dx * dx + dy * dy);
        if (!force && d > r + 2) return false;
        float h = (float) (Math.atan2(dy, dx) / (Math.PI * 2));
        hue = h < 0 ? h + 1f : h;
        sat = (float) Math.min(1.0, d / r);
        recompute();
        return true;
    }

    private int swatchX(int i) {
        return left + W - 10 - 4 * (SW + 4) + 4 + (i % 4) * (SW + 4);
    }

    private int swatchY(int i) {
        return top + 26 + (i / 4) * (SW + 4);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && pickWheel(mx, my, false)) {
            dragging = true;
            return true;
        }
        for (int i = 0; i < PRESETS.length; i++) {
            int x = swatchX(i);
            int y = swatchY(i);
            if (mx >= x && mx < x + SW && my >= y && my < y + SW) {
                colour = PRESETS[i];
                float[] hsv = toHsv(colour);
                hue = hsv[0];
                sat = hsv[1];
                bright = hsv[2];
                brightSlider.show(bright);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging && button == 0) {
            pickWheel(mx, my, true);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    // ------------------------------------------------------------------ drawing

    private void drawPanel(GuiGraphics g) {
        g.fill(left - 2, top - 2, left + W + 2, top + H + 2, 0xFFC9A44C);
        g.fill(left - 1, top - 1, left + W + 1, top + H + 1, 0xFF3A2352);
        g.fill(left, top, left + W, top + H, 0xF0160D22);
        g.drawString(font, title, left + 8, top + 8, 0xFFE9DDF7, false);

        // colour wheel
        ensureWheel(bright);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(WHEEL_ID, wheelX(), wheelY(), 0f, 0f, WHEEL, WHEEL, WHEEL, WHEEL);
        RenderSystem.disableBlend();
        // where the current colour sits on it
        double r = WHEEL / 2.0;
        int px = (int) Math.round(wheelX() + r + Math.cos(hue * Math.PI * 2) * sat * r);
        int py = (int) Math.round(wheelY() + r + Math.sin(hue * Math.PI * 2) * sat * r);
        g.fill(px - 3, py - 3, px + 4, py + 4, 0xFF000000);
        g.fill(px - 2, py - 2, px + 3, py + 3, 0xFFFFFFFF);
        g.fill(px - 1, py - 1, px + 2, py + 2, 0xFF000000 | colour);

        // preview: your colour at your chosen transparency, over a checker so the see-through shows
        int vx = left + 10 + WHEEL + 12, vy = top + 26, vw = 60, vh = 40;
        g.fill(vx - 1, vy - 1, vx + vw + 1, vy + vh + 1, 0xFFC9A44C);
        for (int cy = 0; cy < vh; cy += 8) {
            for (int cx = 0; cx < vw; cx += 8) {
                g.fill(vx + cx, vy + cy, Math.min(vx + vw, vx + cx + 8), Math.min(vy + vh, vy + cy + 8),
                        ((cx + cy) / 8 % 2 == 0) ? 0xFF8A8A8A : 0xFF4A4A4A);
            }
        }
        g.fill(vx, vy, vx + vw, vy + vh, (opacity() << 24) | colour);
        g.drawString(font, Component.translatable("gui.mahou_familiars.aura_preview"), vx, vy + vh + 4, 0xFF9C8DB0, false);
        g.drawString(font, String.format("#%06X", colour), vx, vy + vh + 14, 0xFFE9DDF7, false);

        // presets
        for (int i = 0; i < PRESETS.length; i++) {
            int x = swatchX(i);
            int y = swatchY(i);
            boolean sel = PRESETS[i] == colour;
            g.fill(x - 1, y - 1, x + SW + 1, y + SW + 1, sel ? 0xFFFFE9A8 : 0xFF3A2352);
            g.fill(x, y, x + SW, y + SW, 0xFF000000 | PRESETS[i]);
        }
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
        private final boolean brightness;

        Slider(int x, int y, int w, double value, boolean brightness) {
            super(x, y, w, 16, Component.empty(), value);
            this.brightness = brightness;
            updateMessage();
        }

        void show(double v) {
            this.value = v;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(brightness
                    ? Component.translatable("gui.mahou_familiars.aura_brightness", (int) Math.round(value * 100))
                    : Component.translatable("gui.mahou_familiars.aura_transparency", (int) Math.round(value * MAX_TRANSPARENCY * 100)));
        }

        @Override
        protected void applyValue() {
            if (brightness) {
                bright = (float) value;
                recompute();
            } else {
                transparency = (float) value * MAX_TRANSPARENCY;
            }
        }
    }
}
