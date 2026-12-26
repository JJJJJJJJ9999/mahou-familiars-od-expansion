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
 * While a player uses Od Leak, a towering cone of their aura spirals around them: the round base (5 blocks across at
 * 20,000 max mahou) at their feet, the tip 45 blocks up in the sky. Under the base a half sphere of the same width
 * dips into the ground, so the aura doesn't cut off flat when they jump. Two nested shells of the swirling energy
 * texture twist upward in opposite directions. A few hundred small quads per leaking player.
 */
public final class OdColumn {
    private static final ResourceLocation SWIRL = ResourceLocation.fromNamespaceAndPath("mahou_familiars", "textures/entity/od_swirl.png");
    public static final float MAX_WIDTH = 5.0f;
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
        boolean light = OdPerf.quality() < 0.5;
        SEGMENTS = light ? 12 : SEGMENTS_FULL;
        RINGS = light ? 7 : RINGS_FULL;
        DOME_RINGS = light ? 3 : DOME_RINGS_FULL;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Matrix4f m = new Matrix4f();
        RenderType outer = RenderType.energySwirl(SWIRL, (time * 0.004f) % 1f, (time * -0.012f) % 1f);
        RenderType inner = RenderType.energySwirl(SWIRL, (time * -0.006f) % 1f, (time * -0.02f) % 1f);
        RenderType dark = RenderType.entityTranslucentEmissive(SWIRL);
        boolean anyDark = false;
        for (Map.Entry<Integer, OdClient.Visual> e : OdClient.visuals().entrySet()) {
            OdClient.Visual v = e.getValue();
            if (!v.leaking()) continue;
            Entity ent = mc.level.getEntity(e.getKey());
            if (ent == null || ent.position().distanceTo(cam) > VIEW_DISTANCE) continue;
            float grow = Math.min(1f, (now - v.leakStart() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 30f); // rises over 1.5 s
            float w = Math.max(1.5f, MAX_WIDTH * v.power()) * (0.4f + 0.6f * grow);
            float h = Math.max(6f, MAX_HEIGHT * v.power()) * grow;
            Vec3 p = ent.getPosition(event.getPartialTick().getGameTimeDeltaPartialTick(false));
            float x = (float) (p.x - cam.x), y = (float) (p.y - cam.y), z = (float) (p.z - cam.z);
            int c = OdAuraLayer.scaled(v.colour(), v.opacity());
            // additive glow: scale the colour down so it reads as a translucent haze
            int r = (int) (((c >> 16) & 255) * 0.55f), g = (int) (((c >> 8) & 255) * 0.55f), b = (int) ((c & 255) * 0.55f);
            float spin = time * 0.03f;
            // Dark colours, down to pitch black: a see-through dark haze (glow can't darken), then the glow.
            int shade = OdAuraLayer.shadeAlpha(v.colour(), v.opacity(), 0.55f);
            if (shade > 4) {
                coneAlpha = shade;
                cone(buffers.getBuffer(dark), m, x, y, z, w / 2f * 0.9f, h * 0.94f, spin * 0.7f, 1.0f, 0, 0, 0);
                coneAlpha = 255;
                anyDark = true;
            }
            cone(buffers.getBuffer(outer), m, x, y, z, w / 2f, h, spin, 1.0f, r, g, b);
            cone(buffers.getBuffer(inner), m, x, y, z, w / 2f * 0.8f, h * 0.88f, -spin * 1.4f, -1.0f, r, g, b);
        }
        if (anyDark) buffers.endBatch(dark);
        buffers.endBatch(outer);
        buffers.endBatch(inner);
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    /** Vertex alpha for the cone being drawn (255 for the glow; lower for the dark haze). */
    private static int coneAlpha = 255;

    private static final int SEGMENTS_FULL = 24;
    private static final int RINGS_FULL = 14;
    private static final int DOME_RINGS_FULL = 6;
    // lighter cone when frame rate suffers
    private static int SEGMENTS = SEGMENTS_FULL;
    private static int RINGS = RINGS_FULL;
    private static int DOME_RINGS = DOME_RINGS_FULL;

    /**
     * A cone (base radius {@code rad} at the feet, tip {@code h} above) whose texture twists around it as it rises,
     * plus a half sphere of the same radius below the feet.
     */
    private static void cone(VertexConsumer vc, Matrix4f m, float x, float y, float z, float rad, float h,
                             float spin, float twistDir, int r, int g, int b) {
        float uRepeat = Math.max(2f, rad * 1.2f);
        float vRepeat = Math.max(2f, h / 6f);
        float twist = 1.6f * twistDir; // how far the swirl winds around per full height (in texture widths)
        for (int k = 0; k < RINGS; k++) {
            float f0 = k / (float) RINGS, f1 = (k + 1) / (float) RINGS;
            float r0 = rad * (1f - f0), r1 = rad * (1f - f1);
            float y0 = y + h * f0, y1 = y + h * f1;
            for (int i = 0; i < SEGMENTS; i++) {
                float a0 = (float) (i * Math.PI * 2 / SEGMENTS) + spin;
                float a1 = (float) ((i + 1) * Math.PI * 2 / SEGMENTS) + spin;
                float u0 = i / (float) SEGMENTS * uRepeat, u1 = (i + 1) / (float) SEGMENTS * uRepeat;
                float v0 = f0 * vRepeat, v1 = f1 * vRepeat;
                float t0 = f0 * twist, t1 = f1 * twist;
                vertex(vc, m, x + cos(a0) * r0, y0, z + sin(a0) * r0, u0 + t0, v0, r, g, b, cos(a0), 0.2f, sin(a0));
                vertex(vc, m, x + cos(a1) * r0, y0, z + sin(a1) * r0, u1 + t0, v0, r, g, b, cos(a1), 0.2f, sin(a1));
                vertex(vc, m, x + cos(a1) * r1, y1, z + sin(a1) * r1, u1 + t1, v1, r, g, b, cos(a1), 0.2f, sin(a1));
                vertex(vc, m, x + cos(a0) * r1, y1, z + sin(a0) * r1, u0 + t1, v1, r, g, b, cos(a0), 0.2f, sin(a0));
            }
        }
        // half sphere under the base, so the aura still wraps the player's feet while they're in the air
        for (int k = 0; k < DOME_RINGS; k++) {
            double p0 = k * (Math.PI / 2) / DOME_RINGS, p1 = (k + 1) * (Math.PI / 2) / DOME_RINGS;
            float r0 = (float) (rad * Math.cos(p0)), r1 = (float) (rad * Math.cos(p1));
            float y0 = (float) (y - rad * Math.sin(p0)), y1 = (float) (y - rad * Math.sin(p1));
            for (int i = 0; i < SEGMENTS; i++) {
                float a0 = (float) (i * Math.PI * 2 / SEGMENTS) - spin;
                float a1 = (float) ((i + 1) * Math.PI * 2 / SEGMENTS) - spin;
                float u0 = i / (float) SEGMENTS * uRepeat, u1 = (i + 1) / (float) SEGMENTS * uRepeat;
                float v0 = k / (float) DOME_RINGS, v1 = (k + 1) / (float) DOME_RINGS;
                vertex(vc, m, x + cos(a0) * r0, y0, z + sin(a0) * r0, u0, v0, r, g, b, cos(a0), -0.5f, sin(a0));
                vertex(vc, m, x + cos(a1) * r0, y0, z + sin(a1) * r0, u1, v0, r, g, b, cos(a1), -0.5f, sin(a1));
                vertex(vc, m, x + cos(a1) * r1, y1, z + sin(a1) * r1, u1, v1, r, g, b, cos(a1), -0.5f, sin(a1));
                vertex(vc, m, x + cos(a0) * r1, y1, z + sin(a0) * r1, u0, v1, r, g, b, cos(a0), -0.5f, sin(a0));
            }
        }
    }

    private static float cos(float a) {
        return (float) Math.cos(a);
    }

    private static float sin(float a) {
        return (float) Math.sin(a);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, float x, float y, float z, float u, float v,
                               int r, int g, int b, float nx, float ny, float nz) {
        vc.addVertex(m, x, y, z).setColor(r, g, b, coneAlpha).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
                .setNormal(nx, ny, nz);
    }
}
