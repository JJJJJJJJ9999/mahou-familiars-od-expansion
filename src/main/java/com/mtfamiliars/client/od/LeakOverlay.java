package com.mtfamiliars.client.od;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Od Leak film: a translucent tint in the leaking player's aura colour over every block surface around them (floors,
 * walls, ceilings), growing as the Od Leak expands.
 *
 * <p>Built to stay out of the way of the frame rate:</p>
 * <ul>
 *   <li>Surfaces are worked out per 16x16x16 section, only near the camera. The main thread just copies that
 *       section's block data (and its six neighbours'); the film geometry is then built on a background thread.</li>
 *   <li>Finished sections are uploaded to the GPU a few per frame and then drawn with one buffer draw each.</li>
 *   <li>How many sections are rebuilt per tick, how many are uploaded per frame, the film's range and how many
 *       players' films are shown all follow {@link OdPerf#quality()}, which drops when the film costs frame rate.</li>
 * </ul>
 */
public final class LeakOverlay {
    private static final int RANGE_FULL = 56;
    private static final int RANGE_MIN = 24;
    private static final int BUILDS_FULL = 8;
    private static final int UPLOADS_FULL = 6;
    /** How fast the film spreads (blocks per tick), matching the server's Od Leak growth. */
    private static final double GROWTH_PER_TICK = 1.0;
    private static final float ALPHA = 0.18f;
    private static final float EDGE_ALPHA = 0.38f;
    private static final double EDGE = 2.5;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Mahou Familiars Od Leak film");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static final ConcurrentLinkedQueue<Built> DONE = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger STAMPS = new AtomicInteger();

    /** A finished background build: 4 vertices per quad, each x, y, z, alpha (section-local coordinates). */
    private record Built(int leakId, long key, int stamp, float[] verts, int quads) {}

    private static final class Section {
        final long key;
        VertexBuffer buffer;
        int quads;
        double builtRadius = -1;
        double ox, oy, oz;
        long builtAt;
        boolean pending;
        int stamp;

        Section(long key) {
            this.key = key;
        }

        void close() {
            if (buffer != null) buffer.close();
            buffer = null;
            quads = 0;
        }
    }

    private static final class Leak {
        final int entityId;
        int colour;
        float opacity = 1f;
        double ox, oy, oz;
        double radius;
        final Map<Long, Section> sections = new HashMap<>();

        Leak(int entityId) {
            this.entityId = entityId;
        }

        void close() {
            for (Section s : sections.values()) s.close();
            sections.clear();
        }
    }

    private static final Map<Integer, Leak> LEAKS = new HashMap<>();

    private LeakOverlay() {}

    public static void clear() {
        for (Leak l : LEAKS.values()) l.close();
        LEAKS.clear();
        DONE.clear();
    }

    /** True while any Od Leak film is being shown (used to judge its frame-rate cost). */
    public static boolean active() {
        return !LEAKS.isEmpty();
    }

    // ------------------------------------------------------------------ per tick: decide what to (re)build

    public static void tick(Minecraft mc) {
        if (!OdClientSettings.film) {
            if (active()) clear();
            return;
        }
        if (mc.level == null || mc.player == null) {
            clear();
            return;
        }
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        long now = mc.level.getGameTime();
        double q = OdPerf.quality();
        int range = (int) (RANGE_MIN + (RANGE_FULL - RANGE_MIN) * q);
        int maxLeaks = q < 0.5 ? 1 : 2;

        // pick the leaking players whose film can reach the camera area, nearest first
        List<Map.Entry<Integer, OdClient.Visual>> wanted = new ArrayList<>();
        for (Map.Entry<Integer, OdClient.Visual> e : OdClient.visuals().entrySet()) {
            if (!e.getValue().leaking()) continue;
            Entity ent = mc.level.getEntity(e.getKey());
            if (ent == null) continue;
            if (ent.position().distanceTo(cam) - e.getValue().leakRadius() > range) continue;
            wanted.add(e);
        }
        wanted.sort((a, b) -> Double.compare(dist(mc, a.getKey(), cam), dist(mc, b.getKey(), cam)));
        if (wanted.size() > maxLeaks) wanted = wanted.subList(0, maxLeaks);

        // drop leaks that ended or are out of range
        Iterator<Map.Entry<Integer, Leak>> it = LEAKS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Leak> e = it.next();
            boolean keep = false;
            for (Map.Entry<Integer, OdClient.Visual> w : wanted) if (w.getKey().equals(e.getKey())) keep = true;
            if (!keep) {
                e.getValue().close();
                it.remove();
            }
        }

        int budget = OdPerf.scaled(BUILDS_FULL, 1);
        for (Map.Entry<Integer, OdClient.Visual> w : wanted) {
            OdClient.Visual v = w.getValue();
            Entity ent = mc.level.getEntity(w.getKey());
            Leak leak = LEAKS.computeIfAbsent(w.getKey(), Leak::new);
            if (leak.colour != v.colour()) {
                leak.close(); // new colour: rebuild everything
                leak.colour = v.colour();
            }
            leak.opacity = v.opacity();
            leak.ox = ent.getX();
            leak.oy = ent.getY() + 0.1;
            leak.oz = ent.getZ();
            leak.radius = Math.min(v.leakRadius(), Math.max(1.0, (now - v.leakStart()) * GROWTH_PER_TICK));
            budget = update(mc.level, leak, cam, range, now, budget);
        }
        uploadFinished();
    }

    private static double dist(Minecraft mc, int id, Vec3 cam) {
        Entity e = mc.level.getEntity(id);
        return e == null ? Double.MAX_VALUE : e.position().distanceToSqr(cam);
    }

    /** Works out which sections this leak covers near the camera and queues the most urgent ones. */
    private static int update(Level level, Leak leak, Vec3 cam, int range, long now, int budget) {
        int minSX = SectionPos.blockToSectionCoord(Math.max(cam.x - range, leak.ox - leak.radius));
        int maxSX = SectionPos.blockToSectionCoord(Math.min(cam.x + range, leak.ox + leak.radius));
        int minSY = SectionPos.blockToSectionCoord(Math.max(cam.y - range, leak.oy - leak.radius));
        int maxSY = SectionPos.blockToSectionCoord(Math.min(cam.y + range, leak.oy + leak.radius));
        int minSZ = SectionPos.blockToSectionCoord(Math.max(cam.z - range, leak.oz - leak.radius));
        int maxSZ = SectionPos.blockToSectionCoord(Math.min(cam.z + range, leak.oz + leak.radius));

        Map<Long, Section> keep = new HashMap<>();
        List<Section> todo = new ArrayList<>();
        double r = leak.radius;
        for (int sx = minSX; sx <= maxSX; sx++) {
            for (int sy = minSY; sy <= maxSY; sy++) {
                if (sy < level.getMinSection() || sy >= level.getMaxSection()) continue;
                for (int sz = minSZ; sz <= maxSZ; sz++) {
                    double near = boxDistance(leak, sx, sy, sz, false);
                    if (near > r) continue; // film hasn't reached this section yet
                    long key = SectionPos.asLong(sx, sy, sz);
                    Section s = leak.sections.remove(key);
                    if (s == null) s = new Section(key);
                    keep.put(key, s);
                    if (s.pending) continue;
                    double far = boxDistance(leak, sx, sy, sz, true);
                    boolean moved = Math.abs(s.ox - leak.ox) + Math.abs(s.oy - leak.oy) + Math.abs(s.oz - leak.oz) > 3.0;
                    // the moving front of the film needs rebuilding while it grows through the section
                    boolean front = s.builtRadius < far && r - s.builtRadius > 1.5;
                    // pick up block changes now and then (staggered so they don't all rebuild together)
                    boolean stale = now - s.builtAt > 300 + (Math.floorMod(key, 97));
                    if (s.builtRadius < 0 || moved || front || stale) todo.add(s);
                }
            }
        }
        for (Section s : leak.sections.values()) s.close();
        leak.sections.clear();
        leak.sections.putAll(keep);

        if (budget <= 0 || todo.isEmpty()) return budget;
        todo.sort((a, b) -> Double.compare(sectionDist(leak, a.key), sectionDist(leak, b.key)));
        for (Section s : todo) {
            if (budget-- <= 0) break;
            submit(level, leak, s, now);
        }
        return budget;
    }

    private static double sectionDist(Leak leak, long key) {
        double cx = SectionPos.sectionToBlockCoord(SectionPos.x(key)) + 8;
        double cy = SectionPos.sectionToBlockCoord(SectionPos.y(key)) + 8;
        double cz = SectionPos.sectionToBlockCoord(SectionPos.z(key)) + 8;
        double dx = cx - leak.ox, dy = cy - leak.oy, dz = cz - leak.oz;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Nearest (or furthest) distance from the leak centre to a section's box. */
    private static double boxDistance(Leak leak, int sx, int sy, int sz, boolean furthest) {
        double x0 = sx * 16, y0 = sy * 16, z0 = sz * 16;
        double dx, dy, dz;
        if (furthest) {
            dx = Math.max(Math.abs(leak.ox - x0), Math.abs(leak.ox - (x0 + 16)));
            dy = Math.max(Math.abs(leak.oy - y0), Math.abs(leak.oy - (y0 + 16)));
            dz = Math.max(Math.abs(leak.oz - z0), Math.abs(leak.oz - (z0 + 16)));
        } else {
            dx = Math.max(0, Math.max(x0 - leak.ox, leak.ox - (x0 + 16)));
            dy = Math.max(0, Math.max(y0 - leak.oy, leak.oy - (y0 + 16)));
            dz = Math.max(0, Math.max(z0 - leak.oz, leak.oz - (z0 + 16)));
        }
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ------------------------------------------------------------------ building (copy on the main thread, mesh in the background)

    /** Neighbour offsets: centre, down, up, north, south, west, east. */
    private static final int[][] SIDES = {{0, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    @SuppressWarnings("unchecked")
    private static void submit(Level level, Leak leak, Section s, long now) {
        int sx = SectionPos.x(s.key), sy = SectionPos.y(s.key), sz = SectionPos.z(s.key);
        s.builtAt = now;
        s.builtRadius = leak.radius;
        s.ox = leak.ox;
        s.oy = leak.oy;
        s.oz = leak.oz;

        PalettedContainer<BlockState>[] copies = new PalettedContainer[SIDES.length];
        for (int i = 0; i < SIDES.length; i++) {
            int nsy = sy + SIDES[i][1];
            if (nsy < level.getMinSection() || nsy >= level.getMaxSection()) continue;
            ChunkAccess chunk = level.getChunk(sx + SIDES[i][0], sz + SIDES[i][2]);
            LevelChunkSection sec = chunk.getSection(chunk.getSectionIndexFromSectionY(nsy));
            if (sec == null || sec.hasOnlyAir()) continue;
            copies[i] = sec.getStates().copy(); // snapshot: safe to read on another thread
        }
        if (copies[0] == null) { // all air: nothing to cover
            if (s.buffer != null) s.close();
            return;
        }
        int stamp = STAMPS.incrementAndGet();
        s.stamp = stamp;
        s.pending = true;
        int leakId = leak.entityId;
        double ox = leak.ox, oy = leak.oy, oz = leak.oz, r = leak.radius;
        int bx = SectionPos.sectionToBlockCoord(sx), by = SectionPos.sectionToBlockCoord(sy), bz = SectionPos.sectionToBlockCoord(sz);
        try {
            WORKER.execute(() -> {
                float[] verts;
                int quads;
                try {
                    float[][] out = new float[1][];
                    quads = mesh(copies, bx, by, bz, ox, oy, oz, r, out);
                    verts = out[0];
                } catch (Throwable t) {
                    verts = null;
                    quads = 0;
                }
                DONE.add(new Built(leakId, s.key, stamp, verts, quads));
            });
        } catch (Throwable rejected) {
            s.pending = false;
        }
    }

    private static boolean solid(PalettedContainer<BlockState>[] c, int x, int y, int z) {
        int i = 0;
        if (y < 0) { i = 1; y += 16; }
        else if (y > 15) { i = 2; y -= 16; }
        else if (z < 0) { i = 3; z += 16; }
        else if (z > 15) { i = 4; z -= 16; }
        else if (x < 0) { i = 5; x += 16; }
        else if (x > 15) { i = 6; x -= 16; }
        PalettedContainer<BlockState> p = c[i];
        return p != null && p.get(x, y, z).canOcclude();
    }

    private static final int[][] DIRS = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    /** Background thread: exposed faces of solid blocks within the film's reach, as section-local quads. */
    private static int mesh(PalettedContainer<BlockState>[] c, int bx, int by, int bz,
                            double ox, double oy, double oz, double r, float[][] out) {
        float[] v = new float[1024];
        int n = 0;
        int quads = 0;
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    if (!solid(c, x, y, z)) continue;
                    for (int d = 0; d < 6; d++) {
                        int[] o = DIRS[d];
                        if (solid(c, x + o[0], y + o[1], z + o[2])) continue;
                        double fx = bx + x + 0.5 + o[0] * 0.5;
                        double fy = by + y + 0.5 + o[1] * 0.5;
                        double fz = bz + z + 0.5 + o[2] * 0.5;
                        double dist = Math.sqrt((fx - ox) * (fx - ox) + (fy - oy) * (fy - oy) + (fz - oz) * (fz - oz));
                        if (dist > r) continue;
                        float a = dist > r - EDGE ? EDGE_ALPHA : ALPHA;
                        if (n + 16 > v.length) v = java.util.Arrays.copyOf(v, v.length * 2);
                        for (float[] p : corners(x, y, z, d)) {
                            v[n++] = p[0];
                            v[n++] = p[1];
                            v[n++] = p[2];
                            v[n++] = a;
                        }
                        quads++;
                    }
                }
            }
        }
        out[0] = v;
        return quads;
    }

    /** Corners of each face, slightly lifted off the block so the film doesn't flicker into it. */
    private static float[][] corners(float x, float y, float z, int d) {
        float e = 0.004f;
        return switch (d) {
            case 0 -> new float[][]{{x, y + 1 + e, z}, {x, y + 1 + e, z + 1}, {x + 1, y + 1 + e, z + 1}, {x + 1, y + 1 + e, z}};
            case 1 -> new float[][]{{x, y - e, z}, {x + 1, y - e, z}, {x + 1, y - e, z + 1}, {x, y - e, z + 1}};
            case 2 -> new float[][]{{x + 1 + e, y, z}, {x + 1 + e, y + 1, z}, {x + 1 + e, y + 1, z + 1}, {x + 1 + e, y, z + 1}};
            case 3 -> new float[][]{{x - e, y, z}, {x - e, y, z + 1}, {x - e, y + 1, z + 1}, {x - e, y + 1, z}};
            case 4 -> new float[][]{{x, y, z + 1 + e}, {x + 1, y, z + 1 + e}, {x + 1, y + 1, z + 1 + e}, {x, y + 1, z + 1 + e}};
            default -> new float[][]{{x, y, z - e}, {x, y + 1, z - e}, {x + 1, y + 1, z - e}, {x + 1, y, z - e}};
        };
    }

    /** Main thread: upload a few finished sections (more when frame rate allows). */
    private static void uploadFinished() {
        int budget = OdPerf.scaled(UPLOADS_FULL, 1);
        Built b;
        while (budget > 0 && (b = DONE.poll()) != null) {
            Leak leak = LEAKS.get(b.leakId());
            Section s = leak == null ? null : leak.sections.get(b.key());
            if (s == null || s.stamp != b.stamp()) continue; // outdated
            s.pending = false;
            if (s.buffer != null) s.buffer.close();
            s.buffer = null;
            s.quads = b.quads();
            if (b.quads() > 0 && b.verts() != null) {
                s.buffer = upload(b.verts(), b.quads(), leak.colour);
                budget--;
            }
        }
    }

    private static VertexBuffer upload(float[] v, int quads, int colour) {
        int r = (colour >> 16) & 255, g = (colour >> 8) & 255, b = colour & 255;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(quads * 4 * DefaultVertexFormat.POSITION_COLOR.getVertexSize())) {
            BufferBuilder bb = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0, n = quads * 16; i < n; i += 4) {
                bb.addVertex(v[i], v[i + 1], v[i + 2]).setColor(r, g, b, (int) (v[i + 3] * 255));
            }
            VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
            vb.bind();
            vb.upload(bb.buildOrThrow());
            VertexBuffer.unbind();
            return vb;
        }
    }

    // ------------------------------------------------------------------ drawing

    public static void render(RenderLevelStageEvent event) {
        if (!OdClientSettings.film) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || LEAKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        uploadFinished();
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f view = event.getModelViewMatrix();
        Matrix4f proj = event.getProjectionMatrix();
        ShaderInstance shader = GameRenderer.getPositionColorShader();
        net.minecraft.client.renderer.culling.Frustum frustum = event.getFrustum();
        if (shader == null) return;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // Depth-tested: the film only coats surfaces you can actually see. (Vanilla leaves the depth test switched
        // off after drawing translucent blocks, which let the film show through floors and walls: whole cave
        // systems lit up underneath you.)
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1.0f, -10.0f);
        // gentle breathing of the film
        float pulse = 0.85f + 0.15f * (float) Math.sin((mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) * 0.12);
        RenderSystem.setShaderColor(1f, 1f, 1f, pulse);
        Matrix4f mv = new Matrix4f();
        for (Leak leak : LEAKS.values()) {
            RenderSystem.setShaderColor(1f, 1f, 1f, pulse * leak.opacity); // the player's chosen aura opacity
            for (Section s : leak.sections.values()) {
                if (s.buffer == null || s.quads == 0) continue;
                int bx = SectionPos.sectionToBlockCoord(SectionPos.x(s.key));
                int by = SectionPos.sectionToBlockCoord(SectionPos.y(s.key));
                int bz = SectionPos.sectionToBlockCoord(SectionPos.z(s.key));
                // Off-screen sections cost a draw call for nothing.
                if (frustum != null && !frustum.isVisible(new net.minecraft.world.phys.AABB(bx, by, bz, bx + 16, by + 16, bz + 16))) continue;
                mv.set(view).translate((float) (bx - cam.x), (float) (by - cam.y), (float) (bz - cam.z));
                s.buffer.bind();
                s.buffer.drawWithShader(mv, proj, shader);
            }
        }
        VertexBuffer.unbind();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.polygonOffset(0f, 0f);
        RenderSystem.disablePolygonOffset();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
    }
}
