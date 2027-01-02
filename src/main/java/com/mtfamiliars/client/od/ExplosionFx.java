package com.mtfamiliars.client.od;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Staff of Explosive Od Condensation's blast on 1.20.1, drawn the way Mahou Tsukai draws it on 1.21.1: a bright
 * core and a fiery shell that swell out and fade, smaller fireballs bursting around it a moment later, and three
 * rings of smoke rolling outwards. (Mahou Tsukai 1.20.1 only filled the area with vanilla explosion particles.)
 */
public final class ExplosionFx {
    private static final ResourceLocation WHITE = new ResourceLocation("mahoutsukai", "textures/block/white.png");
    private static final int MAX_PARTS = 96;
    private static final int FULL_BRIGHT = 0xF000F0;

    private static final class Part {
        double x, y, z;
        int delay;
        int age;
        int life;
        float maxR;
        float grow;      // ticks to reach full size
        float r, g, b, a;
        boolean ring;
    }

    private static final List<Part> PARTS = new ArrayList<>();

    private ExplosionFx() {}

    /** A blast of the given strength (Mahou Tsukai's explosion radius) at x, y, z. */
    public static void spawn(double x, double y, double z, int strength) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RandomSource rand = mc.level.random;
        float s = Math.max(2, strength);
        mc.level.playLocalSound(x, y, z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 4.0f,
                (1.0f + (rand.nextFloat() - rand.nextFloat()) * 0.2f) * 0.7f, false);
        add(x, y, z, 0, 34, s, 10, 1f, 1f, 0.95f, 0.85f, false);           // white-hot core
        add(x, y, z, 0, 42, s * 1.25f, 12, 1f, 0.55f, 0.2f, 0.45f, false);  // fiery shell
        for (int i = 0; i < 9; i++) {                                    // fireballs bursting around it
            Vec3 dir = Vec3.directionFromRotation(rand.nextFloat() * 180f - 90f, rand.nextFloat() * 360f);
            double d = s * (0.6 + rand.nextDouble() * 1.2);
            add(x + dir.x * d, y + dir.y * d * 0.6, z + dir.z * d, 2 + rand.nextInt(10), 24 + rand.nextInt(10),
                    s * (0.25f + rand.nextFloat() * 0.2f), 6, 1f, 0.7f, 0.35f, 0.55f, false);
        }
        float[][] rings = {{0.125f, 0.5625f}, {0.5f, 0.6875f}, {0.875f, 0.5625f}}; // height, width
        for (float[] ring : rings) {
            add(x, y + s * (ring[0] - 0.5f) * 1.6f, z, 4, 46, s * ring[1] * 2.2f, 30, 0.16f, 0.15f, 0.14f, 0.5f, true);
        }
    }

    private static void add(double x, double y, double z, int delay, int life, float maxR, float grow,
                            float r, float g, float b, float a, boolean ring) {
        if (PARTS.size() >= MAX_PARTS) return;
        Part p = new Part();
        p.x = x; p.y = y; p.z = z;
        p.delay = delay; p.life = life; p.maxR = maxR; p.grow = grow;
        p.r = r; p.g = g; p.b = b; p.a = a; p.ring = ring;
        PARTS.add(p);
    }

    public static void tick() {
        for (Iterator<Part> it = PARTS.iterator(); it.hasNext(); ) {
            Part p = it.next();
            if (p.delay > 0) {
                p.delay--;
                continue;
            }
            if (++p.age >= p.life) it.remove();
        }
    }

    public static void clear() {
        PARTS.clear();
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || PARTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = RenderType.entityTranslucentEmissive(WHITE);
        VertexConsumer vc = buffers.getBuffer(type);
        Matrix4f m = pose.last().pose();
        for (Part p : PARTS) {
            if (p.delay > 0) continue;
            float t = p.age + partial;
            float grow = Math.min(1f, t / p.grow);
            float radius = p.maxR * (1f - (1f - grow) * (1f - grow)); // swells fast, then settles
            float fade = Math.max(0f, Math.min(1f, (p.life - t) / (p.life * 0.6f)));
            int alpha = (int) (p.a * fade * 255);
            if (alpha <= 2 || radius <= 0.05f) continue;
            int r = (int) (p.r * 255), g = (int) (p.g * 255), b = (int) (p.b * 255);
            float cx = (float) (p.x - cam.x), cy = (float) (p.y - cam.y), cz = (float) (p.z - cam.z);
            if (p.ring) ring(vc, m, cx, cy, cz, radius, r, g, b, alpha);
            else sphere(vc, m, cx, cy, cz, radius, r, g, b, alpha);
        }
        buffers.endBatch(type);
    }

    private static void sphere(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, float rad,
                               int r, int g, int b, int a) {
        int stacks = 10, slices = 16;
        for (int i = 0; i < stacks; i++) {
            double p0 = Math.PI * i / stacks - Math.PI / 2, p1 = Math.PI * (i + 1) / stacks - Math.PI / 2;
            for (int j = 0; j < slices; j++) {
                double t0 = Math.PI * 2 * j / slices, t1 = Math.PI * 2 * (j + 1) / slices;
                v(vc, m, cx, cy, cz, rad, p0, t0, r, g, b, a);
                v(vc, m, cx, cy, cz, rad, p1, t0, r, g, b, a);
                v(vc, m, cx, cy, cz, rad, p1, t1, r, g, b, a);
                v(vc, m, cx, cy, cz, rad, p0, t1, r, g, b, a);
            }
        }
    }

    private static void v(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, float rad, double phi, double theta,
                          int r, int g, int b, int a) {
        float nx = (float) (Math.cos(phi) * Math.cos(theta)), ny = (float) Math.sin(phi), nz = (float) (Math.cos(phi) * Math.sin(theta));
        vc.vertex(m, cx + nx * rad, cy + ny * rad, cz + nz * rad).color(r, g, b, a).uv(0.5f, 0.5f)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL_BRIGHT).normal(nx, ny, nz).endVertex();
    }

    /** A flat ring of smoke, seen from above and below. */
    private static void ring(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, float rad,
                             int r, int g, int b, int a) {
        int seg = 32;
        float in = rad * 0.72f;
        for (int j = 0; j < seg; j++) {
            double t0 = Math.PI * 2 * j / seg, t1 = Math.PI * 2 * (j + 1) / seg;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            for (int side = 0; side < 2; side++) {
                float ny = side == 0 ? 1f : -1f;
                float[][] q = side == 0
                        ? new float[][]{{c0 * in, s0 * in}, {c0 * rad, s0 * rad}, {c1 * rad, s1 * rad}, {c1 * in, s1 * in}}
                        : new float[][]{{c1 * in, s1 * in}, {c1 * rad, s1 * rad}, {c0 * rad, s0 * rad}, {c0 * in, s0 * in}};
                for (float[] pt : q) {
                    vc.vertex(m, cx + pt[0], cy, cz + pt[1]).color(r, g, b, a).uv(0.5f, 0.5f)
                            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL_BRIGHT).normal(0, ny, 0).endVertex();
                }
            }
        }
    }
}
