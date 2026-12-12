package com.mtfamiliars.client.od;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;

import com.mtfamiliars.od.OdProtocol;
import java.util.List;

/**
 * Od Leak "thermal vision" for creatures too far away for the client to have loaded (nearby ones get the real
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

        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        mv.mul(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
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
        MeshData mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);

        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void line(BufferBuilder b, float x0, float y0, float z0, float x1, float y1, float z1, int r, int g, int bl) {
        b.addVertex(x0, y0, z0).setColor(r, g, bl, 220);
        b.addVertex(x1, y1, z1).setColor(r, g, bl, 220);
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
