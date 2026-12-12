package com.mtfamiliars.client.od;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;

import com.mtfamiliars.od.OdProtocol;
import java.util.List;

/**
 * Mana Leak "thermal vision" for creatures too far away for the client to have loaded (nearby ones get the real
 * glowing outline instead): a coloured box drawn through walls. One small batched draw per frame.
 */
public final class LeakMarkers {
    private LeakMarkers() {}

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        List<OdClient.Marker> markers = OdClient.markers();
        Minecraft mc = Minecraft.getInstance();
        if (markers.isEmpty() || mc.level == null) return;
        int far = 0;
        for (OdClient.Marker m : markers) if (mc.level.getEntity(m.id()) == null) far++;
        if (far == 0) return;
        Vec3 cam = event.getCamera().getPosition();

        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        mv.mulPoseMatrix(event.getPoseStack().last().pose());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder b = tess.getBuilder();
        b.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        int cap = OdPerf.scaled(OdProtocol.MAX_SCAN, 24); // fewer boxes when frame rate suffers (nearest first)
        int drawn = 0;
        for (OdClient.Marker m : markers) {
            if (drawn >= cap) break;
            if (mc.level.getEntity(m.id()) != null) continue; // loaded: has a real outline
            drawn++;
            float x = (float) (m.x() - cam.x);
            float y = (float) (m.y() - cam.y);
            float z = (float) (m.z() - cam.z);
            float w = 0.4f;
            float h = Math.max(0.5f, m.height());
            int r = (m.colour() >> 16) & 255;
            int g = (m.colour() >> 8) & 255;
            int bl = m.colour() & 255;
            box(b, x - w, y, z - w, x + w, y + h, z + w, r, g, bl);
        }
        tess.end();

        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        mv.popPose();
        RenderSystem.applyModelViewMatrix();
    }

    private static void line(BufferBuilder b, float x0, float y0, float z0, float x1, float y1, float z1, int r, int g, int bl) {
        b.vertex(x0, y0, z0).color(r, g, bl, 220).endVertex();
        b.vertex(x1, y1, z1).color(r, g, bl, 220).endVertex();
    }

    private static void box(BufferBuilder b, float x0, float y0, float z0, float x1, float y1, float z1, int r, int g, int bl) {
        line(b, x0, y0, z0, x1, y0, z0, r, g, bl);
        line(b, x1, y0, z0, x1, y0, z1, r, g, bl);
        line(b, x1, y0, z1, x0, y0, z1, r, g, bl);
        line(b, x0, y0, z1, x0, y0, z0, r, g, bl);
        line(b, x0, y1, z0, x1, y1, z0, r, g, bl);
        line(b, x1, y1, z0, x1, y1, z1, r, g, bl);
        line(b, x1, y1, z1, x0, y1, z1, r, g, bl);
        line(b, x0, y1, z1, x0, y1, z0, r, g, bl);
        line(b, x0, y0, z0, x0, y1, z0, r, g, bl);
        line(b, x1, y0, z0, x1, y1, z0, r, g, bl);
        line(b, x1, y0, z1, x1, y1, z1, r, g, bl);
        line(b, x0, y0, z1, x0, y1, z1, r, g, bl);
    }
}
