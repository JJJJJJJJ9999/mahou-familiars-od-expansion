package com.mtfamiliars.client.od;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Od Leak marks: a small, fixed-size circle on screen over every creature the leak senses, in its colour, at 30%
 * opacity so the creature still shows through. All circles go to the graphics card in a single draw, and each
 * creature costs one point projected onto the screen.
 */
public final class LeakMarkers {
    private static final ResourceLocation DOT = new ResourceLocation("mahou_familiars", "textures/gui/esp_dot.png");
    /** Circle size in GUI pixels; never changes with distance. */
    private static final float SIZE = 9f;
    private static final int ALPHA = 77; // 30% opaque

    private static final Matrix4f VIEW_PROJ = new Matrix4f();
    private static final Vector4f V = new Vector4f();
    private static double camX, camY, camZ;
    private static float partial;
    private static boolean captured;

    private LeakMarkers() {}

    /** Remembers this frame's camera, so the HUD pass can place the circles. */
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Vec3 cam = event.getCamera().getPosition();
        camX = cam.x;
        camY = cam.y;
        camZ = cam.z;
        VIEW_PROJ.set(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
        partial = event.getPartialTick();
        captured = true;
    }

    public static void renderScreen(GuiGraphics g) {
        int count = LeakDetector.count();
        Minecraft mc = Minecraft.getInstance();
        if (!captured || count == 0 || mc.level == null) return;
        int[] ids = LeakDetector.ids();
        int[] colours = LeakDetector.colours();
        float sw = g.guiWidth(), sh = g.guiHeight(), half = SIZE / 2f;
        Matrix4f m = g.pose().last().pose();
        g.flush();
        BufferBuilder bb = Tesselator.getInstance().getBuilder();
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int drawn = 0;
        double[] where = LeakDetector.positions();
        for (int i = 0; i < count && i < ids.length; i++) {
            Entity e = mc.level.getEntity(ids[i]);
            double x, y, z;
            if (e != null) {
                // Drawn whether or not it's invisible.
                x = e.xo + (e.getX() - e.xo) * partial;
                y = e.yo + (e.getY() - e.yo) * partial + e.getBbHeight() * 0.5;
                z = e.zo + (e.getZ() - e.zo) * partial;
            } else if (where.length >= i * 3 + 3 && !Double.isNaN(where[i * 3])) {
                // Truly invisible: your game doesn't have it, the server said where it is.
                x = where[i * 3];
                y = where[i * 3 + 1];
                z = where[i * 3 + 2];
            } else {
                continue; // left the client since the last pass
            }
            V.set((float) (x - camX), (float) (y - camY), (float) (z - camZ), 1f);
            VIEW_PROJ.transform(V);
            if (V.w < 0.05f) continue; // behind you
            float sx = (V.x / V.w * 0.5f + 0.5f) * sw;
            float sy = (0.5f - V.y / V.w * 0.5f) * sh;
            if (sx < -half || sy < -half || sx > sw + half || sy > sh + half) continue;
            int c = colours[i];
            int r = (c >> 16) & 0xFF, gr = (c >> 8) & 0xFF, b = c & 0xFF;
            float x0 = sx - half, y0 = sy - half, x1 = sx + half, y1 = sy + half;
            bb.vertex(m, x0, y1, 0).uv(0, 1).color(r, gr, b, ALPHA).endVertex();
            bb.vertex(m, x1, y1, 0).uv(1, 1).color(r, gr, b, ALPHA).endVertex();
            bb.vertex(m, x1, y0, 0).uv(1, 0).color(r, gr, b, ALPHA).endVertex();
            bb.vertex(m, x0, y0, 0).uv(0, 0).color(r, gr, b, ALPHA).endVertex();
            drawn++;
        }
        BufferBuilder.RenderedBuffer built = bb.end();
        if (drawn == 0) {
            built.release();
            return;
        }
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, DOT);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        BufferUploader.drawWithShader(built);
        RenderSystem.enableDepthTest();
    }
}
