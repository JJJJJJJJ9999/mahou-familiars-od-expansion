package com.mtfamiliars.client.od;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;

import java.util.Map;

/**
 * While a player uses Od Leak, a towering column of their aura flows around them: 20 x 20 blocks wide and 45 blocks
 * high at 20,000 max mahou (smaller below that). Two nested shells of the swirling energy texture scroll in
 * opposite directions. Only 20 quads per leaking player.
 */
public final class OdColumn {
    private static final ResourceLocation SWIRL = ResourceLocation.withDefaultNamespace("textures/entity/creeper/creeper_armor.png");
    public static final float MAX_WIDTH = 20.0f;
    public static final float MAX_HEIGHT = 45.0f;
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final double VIEW_DISTANCE = 192.0;

    private OdColumn() {}

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        long now = mc.level.getGameTime();
        float time = now + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean any = false;
        for (OdClient.Visual v : OdClient.visuals().values()) if (v.leaking()) any = true;
        if (!any) return;

        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        mv.mul(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Matrix4f m = new Matrix4f();
        RenderType outer = RenderType.energySwirl(SWIRL, (time * 0.004f) % 1f, (time * -0.012f) % 1f);
        RenderType inner = RenderType.energySwirl(SWIRL, (time * -0.006f) % 1f, (time * -0.02f) % 1f);
        for (Map.Entry<Integer, OdClient.Visual> e : OdClient.visuals().entrySet()) {
            OdClient.Visual v = e.getValue();
            if (!v.leaking()) continue;
            Entity ent = mc.level.getEntity(e.getKey());
            if (ent == null || ent.position().distanceTo(cam) > VIEW_DISTANCE) continue;
            float grow = Math.min(1f, (now - v.leakStart() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 30f); // rises over 1.5 s
            float w = Math.max(3f, MAX_WIDTH * v.power()) * (0.3f + 0.7f * grow);
            float h = Math.max(6f, MAX_HEIGHT * v.power()) * grow;
            Vec3 p = ent.getPosition(event.getPartialTick().getGameTimeDeltaPartialTick(false));
            float x = (float) (p.x - cam.x), y = (float) (p.y - cam.y), z = (float) (p.z - cam.z);
            int c = v.colour();
            // additive glow: scale the colour down so it reads as a translucent haze
            int r = (int) (((c >> 16) & 255) * 0.55f), g = (int) (((c >> 8) & 255) * 0.55f), b = (int) ((c & 255) * 0.55f);
            column(buffers.getBuffer(outer), m, x, y, z, w, h, r, g, b);
            column(buffers.getBuffer(inner), m, x, y, z, w * 0.82f, h * 0.9f, r, g, b);
        }
        buffers.endBatch(outer);
        buffers.endBatch(inner);
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void column(VertexConsumer vc, Matrix4f m, float x, float y, float z, float w, float h, int r, int g, int b) {
        float hw = w / 2f;
        float x0 = x - hw, x1 = x + hw, z0 = z - hw, z1 = z + hw, y0 = y, y1 = y + h;
        float uw = w / 6f, vh = h / 6f;
        // four sides and the top; the swirl render type draws both sides of each quad
        quad(vc, m, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, uw, vh, r, g, b, 0, 0, -1);
        quad(vc, m, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, uw, vh, r, g, b, 0, 0, 1);
        quad(vc, m, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, uw, vh, r, g, b, -1, 0, 0);
        quad(vc, m, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, uw, vh, r, g, b, 1, 0, 0);
        quad(vc, m, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, uw, uw, r, g, b, 0, 1, 0);
    }

    private static void quad(VertexConsumer vc, Matrix4f m,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float u, float v, int r, int g, int b, float nx, float ny, float nz) {
        vertex(vc, m, ax, ay, az, 0, v, r, g, b, nx, ny, nz);
        vertex(vc, m, bx, by, bz, u, v, r, g, b, nx, ny, nz);
        vertex(vc, m, cx, cy, cz, u, 0, r, g, b, nx, ny, nz);
        vertex(vc, m, dx, dy, dz, 0, 0, r, g, b, nx, ny, nz);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, float x, float y, float z, float u, float v,
                               int r, int g, int b, float nx, float ny, float nz) {
        vc.addVertex(m, x, y, z).setColor(r, g, b, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
                .setNormal(nx, ny, nz);
    }
}
