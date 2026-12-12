package com.mtfamiliars.client.od;

import com.mtfamiliars.od.OdProtocol;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.List;

/**
 * Od Leak "thermal vision": a coloured rectangle on screen around every creature the leak detects (purple modded,
 * green peaceful, white neutral, red hostile, blue players), seen through walls.
 * Only creatures your game has loaded are shown.
 */
public final class LeakMarkers {
    private LeakMarkers() {}

    // Camera of the last rendered frame, used to place the boxes on screen.
    private static final Matrix4f VIEW_PROJ = new Matrix4f();
    private static double camX, camY, camZ;
    private static float partial;
    private static boolean captured;

    /** Remembers this frame's camera (cheap: two matrix copies), so the HUD pass can project creatures. */
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Vec3 cam = event.getCamera().getPosition();
        camX = cam.x;
        camY = cam.y;
        camZ = cam.z;
        VIEW_PROJ.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        captured = true;
    }

    /**
     * Draws a 2D rectangle around every creature Od Leak detects, in its detection colour, through walls.
     * Each box is four thin fills on the HUD, so hundreds cost almost nothing (no re-rendering of the creature and
     * no full-screen outline effect, unlike the glowing outline this replaces).
     */
    public static void renderScreen(GuiGraphics g) {
        List<OdClient.Marker> markers = OdClient.markers();
        Minecraft mc = Minecraft.getInstance();
        if (!captured || markers.isEmpty() || mc.level == null || mc.player == null) return;
        int sw = g.guiWidth();
        int sh = g.guiHeight();
        Vector4f v = new Vector4f();
        int cap = OdPerf.scaled(OdProtocol.MAX_SCAN, 48);
        int drawn = 0;
        for (OdClient.Marker m : markers) {
            if (drawn >= cap) break;
            if (m.id() == mc.player.getId()) continue;
            Entity e = mc.level.getEntity(m.id());
            if (e == null) continue; // not loaded on this client: not shown
            AABB bb = e.getBoundingBox();
            double dx = Mth.lerp(partial, e.xo, e.getX()) - e.getX();
            double dy = Mth.lerp(partial, e.yo, e.getY()) - e.getY();
            double dz = Mth.lerp(partial, e.zo, e.getZ()) - e.getZ();
            double x0 = bb.minX + dx, y0 = bb.minY + dy, z0 = bb.minZ + dz;
            double x1 = bb.maxX + dx, y1 = bb.maxY + dy, z1 = bb.maxZ + dz;
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            boolean behind = false;
            for (int i = 0; i < 8 && !behind; i++) {
                v.set((float) (((i & 1) == 0 ? x0 : x1) - camX), (float) (((i & 2) == 0 ? y0 : y1) - camY),
                        (float) (((i & 4) == 0 ? z0 : z1) - camZ), 1f);
                VIEW_PROJ.transform(v);
                if (v.w < 0.05f) {
                    behind = true; // partly behind the camera: skip rather than draw a wrong box
                    break;
                }
                float sx = (v.x / v.w * 0.5f + 0.5f) * sw;
                float sy = (0.5f - v.y / v.w * 0.5f) * sh;
                minX = Math.min(minX, sx);
                maxX = Math.max(maxX, sx);
                minY = Math.min(minY, sy);
                maxY = Math.max(maxY, sy);
            }
            if (behind || maxX < 0 || maxY < 0 || minX > sw || minY > sh) continue;
            int l = Math.round(minX), t = Math.round(minY), r = Math.round(maxX), b = Math.round(maxY);
            if (r - l < 3) { l--; r++; }
            if (b - t < 3) { t--; b++; }
            int colour = 0xE0000000 | (m.colour() & 0xFFFFFF);
            frame(g, l - 1, t - 1, r + 1, b + 1, 0x70000000); // dark rim so it reads on any background
            frame(g, l, t, r, b, colour);
            drawn++;
        }
    }

    private static void frame(GuiGraphics g, int l, int t, int r, int b, int colour) {
        g.fill(l, t, r, t + 1, colour);
        g.fill(l, b - 1, r, b, colour);
        g.fill(l, t + 1, l + 1, b - 1, colour);
        g.fill(r - 1, t + 1, r, b - 1, colour);
    }
}
