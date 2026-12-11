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
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Od Leak film: a translucent tint in the leaking player's aura colour that spreads out from their feet over every
 * block surface around them (floors, walls, ceilings), growing as the Od Leak expands.
 *
 * <p>Kept cheap: surfaces are found per 16x16x16 section, only near the camera, and each section's film is baked
 * once into a GPU vertex buffer. A few sections are (re)built per tick, nearest first; drawing a frame is then just
 * one buffer draw per section. At most two leaking players are drawn at a time.</p>
 */
public final class LeakOverlay {
    /** Only sections within this distance of the camera get a film. */
    private static final int RANGE = 56;
    private static final int BUILDS_PER_TICK = 8;
    private static final int MAX_LEAKS = 2;
    /** How fast the film spreads (blocks per tick), matching the server's Od Leak growth. */
    private static final double GROWTH_PER_TICK = 1.0;
    private static final float ALPHA = 0.18f;
    private static final float EDGE_ALPHA = 0.38f;
    private static final double EDGE = 3.0;
    /** Width of the soft fade-in right at the film's front (blocks). */
    private static final double RIM = 0.9;

    private static final class Section {
        final long key;
        VertexBuffer buffer;
        int quads;
        double builtRadius = -1;
        double ox, oy, oz;
        long builtAt;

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
    }

    // ------------------------------------------------------------------ per tick: decide what to (re)build

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            clear();
            return;
        }
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        long now = mc.level.getGameTime();

        // pick the leaking players whose film can reach the camera area, nearest first
        List<Map.Entry<Integer, OdClient.Visual>> wanted = new ArrayList<>();
        for (Map.Entry<Integer, OdClient.Visual> e : OdClient.visuals().entrySet()) {
            if (!e.getValue().leaking()) continue;
            Entity ent = mc.level.getEntity(e.getKey());
            if (ent == null) continue;
            if (ent.position().distanceTo(cam) - e.getValue().leakRadius() > RANGE) continue;
            wanted.add(e);
        }
        wanted.sort((a, b) -> Double.compare(dist(mc, a.getKey(), cam), dist(mc, b.getKey(), cam)));
        if (wanted.size() > MAX_LEAKS) wanted = wanted.subList(0, MAX_LEAKS);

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

        int budget = BUILDS_PER_TICK;
        for (Map.Entry<Integer, OdClient.Visual> w : wanted) {
            OdClient.Visual v = w.getValue();
            Entity ent = mc.level.getEntity(w.getKey());
            Leak leak = LEAKS.computeIfAbsent(w.getKey(), Leak::new);
            if (leak.colour != v.colour()) {
                leak.close(); // new colour: rebuild everything
                leak.colour = v.colour();
            }
            leak.ox = ent.getX();
            leak.oy = ent.getY() + 0.1;
            leak.oz = ent.getZ();
            leak.radius = Math.min(v.leakRadius(), Math.max(1.0, (now - v.leakStart()) * GROWTH_PER_TICK));
            budget = update(mc.level, leak, cam, now, budget);
        }
    }

    private static double dist(Minecraft mc, int id, Vec3 cam) {
        Entity e = mc.level.getEntity(id);
        return e == null ? Double.MAX_VALUE : e.position().distanceToSqr(cam);
    }

    /** Works out which sections this leak covers near the camera and rebuilds the most urgent ones. */
    private static int update(Level level, Leak leak, Vec3 cam, long now, int budget) {
        int minSX = SectionPos.blockToSectionCoord(Math.max(cam.x - RANGE, leak.ox - leak.radius));
        int maxSX = SectionPos.blockToSectionCoord(Math.min(cam.x + RANGE, leak.ox + leak.radius));
        int minSY = SectionPos.blockToSectionCoord(Math.max(cam.y - RANGE, leak.oy - leak.radius));
        int maxSY = SectionPos.blockToSectionCoord(Math.min(cam.y + RANGE, leak.oy + leak.radius));
        int minSZ = SectionPos.blockToSectionCoord(Math.max(cam.z - RANGE, leak.oz - leak.radius));
        int maxSZ = SectionPos.blockToSectionCoord(Math.min(cam.z + RANGE, leak.oz + leak.radius));

        Map<Long, Section> keep = new HashMap<>();
        List<Section> todo = new ArrayList<>();
        double r = leak.radius;
        for (int sx = minSX; sx <= maxSX; sx++) {
            for (int sy = minSY; sy <= maxSY; sy++) {
                if (sy < level.getMinSection() || sy >= level.getMaxSection()) continue;
                for (int sz = minSZ; sz <= maxSZ; sz++) {
                    double near = boxDistance(leak, sx, sy, sz, false);
                    if (near > r + RIM) continue; // film hasn't reached this section yet
                    long key = SectionPos.asLong(sx, sy, sz);
                    Section s = leak.sections.remove(key);
                    if (s == null) s = new Section(key);
                    keep.put(key, s);
                    double far = boxDistance(leak, sx, sy, sz, true);
                    boolean moved = Math.abs(s.ox - leak.ox) + Math.abs(s.oy - leak.oy) + Math.abs(s.oz - leak.oz) > 3.0;
                    // the moving front of the film needs rebuilding while it grows through the section
                    boolean front = s.builtRadius < far + RIM && r - s.builtRadius > 0.5;
                    boolean stale = now - s.builtAt > 200; // pick up block changes now and then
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
            build(level, leak, s, now);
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

    // ------------------------------------------------------------------ building one section

    private static final int[][] DIRS = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    /** 18x18x18 "is a full solid block" grid: the section plus a one block border, read straight from chunk data. */
    private static boolean[] solidGrid(Level level, int bx, int by, int bz) {
        boolean[] grid = new boolean[18 * 18 * 18];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        ChunkAccess chunk = null;
        int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;
        for (int x = -1; x <= 16; x++) {
            for (int z = -1; z <= 16; z++) {
                int wx = bx + x, wz = bz + z;
                if ((wx >> 4) != chunkX || (wz >> 4) != chunkZ) {
                    chunkX = wx >> 4;
                    chunkZ = wz >> 4;
                    chunk = level.getChunk(chunkX, chunkZ);
                }
                for (int y = -1; y <= 16; y++) {
                    int wy = by + y;
                    if (wy < level.getMinBuildHeight() || wy >= level.getMaxBuildHeight()) continue;
                    LevelChunkSection sec = chunk.getSection(chunk.getSectionIndex(wy));
                    if (sec.hasOnlyAir()) continue;
                    BlockState st = sec.getBlockState(wx & 15, wy & 15, wz & 15);
                    if (st.isAir()) continue;
                    pos.set(wx, wy, wz);
                    grid[((x + 1) * 18 + (y + 1)) * 18 + (z + 1)] = st.isSolidRender(level, pos);
                }
            }
        }
        return grid;
    }

    private static void build(Level level, Leak leak, Section s, long now) {
        s.builtAt = now;
        s.builtRadius = leak.radius;
        s.ox = leak.ox;
        s.oy = leak.oy;
        s.oz = leak.oz;
        int bx = SectionPos.sectionToBlockCoord(SectionPos.x(s.key));
        int by = SectionPos.sectionToBlockCoord(SectionPos.y(s.key));
        int bz = SectionPos.sectionToBlockCoord(SectionPos.z(s.key));
        boolean[] grid = solidGrid(level, bx, by, bz);
        double r = leak.radius;

        // Collect exposed faces near the film, split into four half-block patches. Each corner gets its own
        // transparency from its distance to the centre, so the front glides smoothly across blocks.
        List<float[]> faces = new ArrayList<>();
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    if (!grid[((x + 1) * 18 + (y + 1)) * 18 + (z + 1)]) continue;
                    for (int d = 0; d < 6; d++) {
                        int[] o = DIRS[d];
                        if (grid[((x + 1 + o[0]) * 18 + (y + 1 + o[1])) * 18 + (z + 1 + o[2])]) continue;
                        double fx = bx + x + 0.5 + o[0] * 0.5;
                        double fy = by + y + 0.5 + o[1] * 0.5;
                        double fz = bz + z + 0.5 + o[2] * 0.5;
                        double dist = Math.sqrt((fx - leak.ox) * (fx - leak.ox) + (fy - leak.oy) * (fy - leak.oy) + (fz - leak.oz) * (fz - leak.oz));
                        if (dist > r + 0.75) continue;
                        addPatches(faces, corners(x, y, z, d), bx, by, bz, leak, r);
                    }
                }
            }
        }
        if (s.buffer != null) s.buffer.close();
        s.buffer = null;
        s.quads = faces.size();
        if (faces.isEmpty()) return;
        s.buffer = upload(faces, leak.colour);
    }

    /**
     * Film transparency at a point {@code d} blocks from the centre when the film has reached {@code r}: fully clear
     * at the front, a bright rim just behind it, then the normal tint further in.
     */
    private static float alphaAt(double d, double r) {
        double x = r - d;
        if (x <= 0) return 0f;
        if (x < RIM) return (float) (EDGE_ALPHA * (x / RIM));
        if (x < EDGE) return (float) (EDGE_ALPHA + (ALPHA - EDGE_ALPHA) * ((x - RIM) / (EDGE - RIM)));
        return ALPHA;
    }

    /** Splits a face into 2x2 patches (half a block each) with a transparency per corner. */
    private static void addPatches(List<float[]> out, float[][] c, int bx, int by, int bz, Leak leak, double r) {
        float[] m01 = mid(c[0], c[1]), m12 = mid(c[1], c[2]), m23 = mid(c[2], c[3]), m30 = mid(c[3], c[0]);
        float[] ctr = mid(m01, m23);
        float[][][] patches = {
                {c[0], m01, ctr, m30}, {m01, c[1], m12, ctr}, {ctr, m12, c[2], m23}, {m30, ctr, m23, c[3]}
        };
        for (float[][] q : patches) {
            float[] patch = new float[16];
            boolean visible = false;
            for (int k = 0; k < 4; k++) {
                float[] v = q[k];
                double dx = bx + v[0] - leak.ox, dy = by + v[1] - leak.oy, dz = bz + v[2] - leak.oz;
                float a = alphaAt(Math.sqrt(dx * dx + dy * dy + dz * dz), r);
                patch[k * 4] = v[0];
                patch[k * 4 + 1] = v[1];
                patch[k * 4 + 2] = v[2];
                patch[k * 4 + 3] = a;
                if (a > 0.004f) visible = true;
            }
            if (visible) out.add(patch);
        }
    }

    private static float[] mid(float[] a, float[] b) {
        return new float[]{(a[0] + b[0]) * 0.5f, (a[1] + b[1]) * 0.5f, (a[2] + b[2]) * 0.5f};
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

    private static VertexBuffer upload(List<float[]> faces, int colour) {
        int r = (colour >> 16) & 255, g = (colour >> 8) & 255, b = colour & 255;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(faces.size() * 4 * DefaultVertexFormat.POSITION_COLOR.getVertexSize())) {
            BufferBuilder bb = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (float[] f : faces) {
                for (int k = 0; k < 4; k++) {
                    bb.addVertex(f[k * 4], f[k * 4 + 1], f[k * 4 + 2]).setColor(r, g, b, (int) (f[k * 4 + 3] * 255));
                }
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
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || LEAKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f view = event.getModelViewMatrix();
        Matrix4f proj = event.getProjectionMatrix();
        ShaderInstance shader = GameRenderer.getPositionColorShader();
        if (shader == null) return;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1.0f, -10.0f);
        // gentle breathing of the film
        float pulse = 0.85f + 0.15f * (float) Math.sin((mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) * 0.12);
        RenderSystem.setShaderColor(1f, 1f, 1f, pulse);
        Matrix4f mv = new Matrix4f();
        for (Leak leak : LEAKS.values()) {
            for (Section s : leak.sections.values()) {
                if (s.buffer == null || s.quads == 0) continue;
                int bx = SectionPos.sectionToBlockCoord(SectionPos.x(s.key));
                int by = SectionPos.sectionToBlockCoord(SectionPos.y(s.key));
                int bz = SectionPos.sectionToBlockCoord(SectionPos.z(s.key));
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
        RenderSystem.disableBlend();
    }
}
