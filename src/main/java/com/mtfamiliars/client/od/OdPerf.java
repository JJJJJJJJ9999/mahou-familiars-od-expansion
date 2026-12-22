package com.mtfamiliars.client.od;

import net.minecraft.client.Minecraft;

/**
 * Keeps the Od Leak visuals from costing frame rate. It learns your normal FPS while no Od Leak is on screen, and
 * while one is, checks every second: if FPS has fallen clearly below normal it lowers {@link #quality()} (fewer
 * film updates per tick, shorter film range, fewer outlined and boxed creatures, a simpler cone); once FPS is back
 * near normal it slowly raises it again.
 */
public final class OdPerf {
    private static final double MIN = 0.2;
    private static double quality = 1.0;
    private static double baseline = -1;
    private static int ticks;

    private OdPerf() {}

    /** 0.2 (lightest) .. 1.0 (full detail). */
    public static double quality() {
        return quality;
    }

    /** Scales a count by the current quality, never below {@code min}. */
    public static int scaled(int full, int min) {
        return Math.max(min, (int) Math.round(full * quality));
    }

    static void tick(Minecraft mc, boolean espActive) {
        if (++ticks % 20 != 0) return;
        int fps = mc.getFps();
        if (fps <= 0) return;
        if (!espActive) {
            // learn the normal frame rate, and recover quality while nothing is being drawn
            baseline = baseline < 0 ? fps : baseline * 0.8 + fps * 0.2;
            quality = Math.min(1.0, quality + 0.1);
            return;
        }
        double normal = baseline > 0 ? baseline : 60.0;
        if (fps < normal * 0.85 && fps < 240) {
            quality = Math.max(MIN, quality - (fps < normal * 0.6 ? 0.25 : 0.12));
        } else if (fps >= normal * 0.95) {
            quality = Math.min(1.0, quality + 0.05);
        }
    }
}
