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
            // Off screen: skip it (the cone is tall, so this checks its whole height, not just the player).
            net.minecraft.client.renderer.culling.Frustum fr = event.getFrustum();
            if (fr != null && !fr.isVisible(new net.minecraft.world.phys.AABB(p.x - w / 2f, p.y - w / 2f, p.z - w / 2f,
                    p.x + w / 2f, p.y + h, p.z + w / 2f))) continue;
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
        // Drawn without writing depth: the aura is a see-through glow, so particles, flames and other effects behind
        // or inside it are still drawn and show through it instead of being hidden.
        RenderSystem.depthMask(false);
        try {
            if (anyDark) buffers.endBatch(dark);
            buffers.endBatch(outer);
            buffers.endBatch(inner);
        } finally {
            RenderSystem.depthMask(true);
        }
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
    /** Unit circle, one entry per segment edge (rebuilt only when the detail level changes). */
    private static float[] baseCos = new float[0], baseSin = new float[0];
    private static final float[] COS = new float[SEGMENTS_FULL + 1], SIN = new float[SEGMENTS_FULL + 1];
    private static final float[] DCOS = new float[SEGMENTS_FULL + 1], DSIN = new float[SEGMENTS_FULL + 1];
    private static final float[] DOME_R = new float[DOME_RINGS_FULL + 1], DOME_Y = new float[DOME_RINGS_FULL + 1];

    /** The circle turned by {@code spin}: two trig calls per cone instead of eight per quad. */
    private static void rotated(float spin, float[] cos, float[] sin) {
        if (baseCos.length != SEGMENTS + 1) {
            baseCos = new float[SEGMENTS + 1];
            baseSin = new float[SEGMENTS + 1];
            for (int i = 0; i <= SEGMENTS; i++) {
                double a = i * Math.PI * 2 / SEGMENTS;
                baseCos[i] = (float) Math.cos(a);
                baseSin[i] = (float) Math.sin(a);
            }
        }
        float cs = (float) Math.cos(spin), sn = (float) Math.sin(spin);
        for (int i = 0; i <= SEGMENTS; i++) {
            cos[i] = baseCos[i] * cs - baseSin[i] * sn;
            sin[i] = baseSin[i] * cs + baseCos[i] * sn;
        }
    }

    private static void cone(VertexConsumer vc, Matrix4f m, float x, float y, float z, float rad, float h,
                             float spin, float twistDir, int r, int g, int b) {
        rotated(spin, COS, SIN);
        rotated(-spin, DCOS, DSIN);
        for (int k = 0; k <= DOME_RINGS; k++) {
            double ph = k * (Math.PI / 2) / DOME_RINGS;
            DOME_R[k] = (float) Math.cos(ph);
            DOME_Y[k] = (float) Math.sin(ph);
        }
        float uRepeat = Math.max(2f, rad * 1.2f);
        float vRepeat = Math.max(2f, h / 6f);
        float twist = 1.6f * twistDir; // how far the swirl winds around per full height (in texture widths)
        for (int k = 0; k < RINGS; k++) {
            float f0 = k / (float) RINGS, f1 = (k + 1) / (float) RINGS;
            float r0 = rad * (1f - f0), r1 = rad * (1f - f1);
            float y0 = y + h * f0, y1 = y + h * f1;
            float v0 = f0 * vRepeat, v1 = f1 * vRepeat;
            float t0 = f0 * twist, t1 = f1 * twist;
            for (int i = 0; i < SEGMENTS; i++) {
                float c0 = COS[i], s0 = SIN[i], c1 = COS[i + 1], s1 = SIN[i + 1];
                float u0 = i / (float) SEGMENTS * uRepeat, u1 = (i + 1) / (float) SEGMENTS * uRepeat;
                vertex(vc, m, x + c0 * r0, y0, z + s0 * r0, u0 + t0, v0, r, g, b, c0, 0.2f, s0);
                vertex(vc, m, x + c1 * r0, y0, z + s1 * r0, u1 + t0, v0, r, g, b, c1, 0.2f, s1);
                vertex(vc, m, x + c1 * r1, y1, z + s1 * r1, u1 + t1, v1, r, g, b, c1, 0.2f, s1);
                vertex(vc, m, x + c0 * r1, y1, z + s0 * r1, u0 + t1, v1, r, g, b, c0, 0.2f, s0);
            }
        }
        // half sphere under the base, so the aura still wraps the player's feet while they're in the air
        for (int k = 0; k < DOME_RINGS; k++) {
            float r0 = rad * DOME_R[k], r1 = rad * DOME_R[k + 1];
            float y0 = y - rad * DOME_Y[k], y1 = y - rad * DOME_Y[k + 1];
            float v0 = k / (float) DOME_RINGS, v1 = (k + 1) / (float) DOME_RINGS;
            for (int i = 0; i < SEGMENTS; i++) {
                float c0 = DCOS[i], s0 = DSIN[i], c1 = DCOS[i + 1], s1 = DSIN[i + 1];
                float u0 = i / (float) SEGMENTS * uRepeat, u1 = (i + 1) / (float) SEGMENTS * uRepeat;
                vertex(vc, m, x + c0 * r0, y0, z + s0 * r0, u0, v0, r, g, b, c0, -0.5f, s0);
                vertex(vc, m, x + c1 * r0, y0, z + s1 * r0, u1, v0, r, g, b, c1, -0.5f, s1);
                vertex(vc, m, x + c1 * r1, y1, z + s1 * r1, u1, v1, r, g, b, c1, -0.5f, s1);
                vertex(vc, m, x + c0 * r1, y1, z + s0 * r1, u0, v1, r, g, b, c0, -0.5f, s0);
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
