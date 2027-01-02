package com.mtfamiliars.compat;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Speeds up Mahou Tsukai's leyline (Mystic Eyes of Leyline Perception) and Rho Aias rendering, without changing how
 * they look. Used by the LeylineRenderMixin, RhoAiasRenderMixin and MahouRenderTypeCacheMixin; if anything here
 * stops matching Mahou Tsukai, it switches itself off and Mahou Tsukai renders as it normally would.
 * <ul>
 *   <li><b>Batching.</b> Mahou Tsukai sends every beam piece and rune ring to the graphics card as its own draw
 *       (about 7 per leyline column, hundreds of columns in view). Here they are collected and drawn together,
 *       one draw per texture / style.</li>
 *   <li><b>Reused render styles.</b> It also creates a brand-new render style object for every piece, every frame,
 *       each with a unique name. (On 1.21.1 these are also stored in a cache that only ever grows.) The same
 *       style is now reused.</li>
 *   <li><b>Leyline scan cache.</b> Every frame it worked out, column by column, which of the ~40,000 columns within
 *       range hold a leyline. That's now only redone when you move to another block.</li>
 * </ul>
 */
public final class MahouRenderPatch {
    private MahouRenderPatch() {}

    // ------------------------------------------------------------------ batching

    /** A buffer source that holds each render style's geometry until {@link #flush()}. */
    private static final class BatchSource extends MultiBufferSource.BufferSource {
        private static final int MAX_STYLES = 48;
        private boolean flushing;

        BatchSource() {
            super(new ByteBufferBuilder(256), new LinkedHashMap<>());
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            if (!fixedBuffers.containsKey(type) && fixedBuffers.size() < MAX_STYLES) {
                fixedBuffers.put(type, new ByteBufferBuilder(type.bufferSize()));
            }
            return super.getBuffer(type);
        }

        /** Mahou Tsukai ends the batch after every piece; held back until the end of the whole effect. */
        @Override
        public void endBatch(RenderType type) {
            if (!flushing && fixedBuffers.containsKey(type)) return;
            super.endBatch(type);
        }

        void flush() {
            flushing = true;
            try {
                endBatch();
            } finally {
                flushing = false;
            }
        }
    }

    private static BatchSource batch;
    private static boolean batchFailed;

    /** The buffer source Mahou Tsukai's leyline / Rho Aias renderers draw into. */
    public static MultiBufferSource.BufferSource source(MultiBufferSource.BufferSource vanilla) {
        if (batchFailed) return vanilla;
        try {
            if (batch == null) batch = new BatchSource();
            return batch;
        } catch (Throwable t) {
            batchFailed = true;
            LogUtils.getLogger().warn("Mahou Familiars: Mahou Tsukai render batching disabled", t);
            return vanilla;
        }
    }

    // ------------------------------------------------------------------ blood circles

    /**
     * Each blood circle is a dozen small pieces in 9 textures, and Minecraft's shared buffer draws every time the
     * texture changes, so each circle cost about a dozen draw calls every frame. Circles are collected here instead
     * and drawn together after all block entities: one draw per texture for every circle on screen.
     */
    private static BatchSource circles;
    private static boolean circlesPending;

    /** The buffer a blood circle draws into: the shared circle batch, or {@code given} if batching isn't safe. */
    public static MultiBufferSource circleSource(MultiBufferSource given) {
        // Only take over Minecraft's own buffer; shader packs (Iris) and other mods pass their own.
        if (batchFailed || given != net.minecraft.client.Minecraft.getInstance().renderBuffers().bufferSource()) return given;
        try {
            if (circles == null) circles = new BatchSource();
        } catch (Throwable t) {
            batchFailed = true;
            LogUtils.getLogger().warn("Mahou Familiars: blood circle batching disabled", t);
            return given;
        }
        circlesPending = true;
        return circles;
    }

    /**
     * Start of a frame: the last frame's circles should all have been drawn after its block entity pass. If they
     * weren't (another mod changed the render order), batching is switched off so circles go back to normal.
     */
    public static void circleFrameStart() {
        if (!circlesPending) return;
        LogUtils.getLogger().warn("Mahou Familiars: blood circles weren't drawn at the end of the block entity pass; batching them is disabled");
        batchFailed = true;
        flushCircles();
    }

    /** Draws the blood circles collected this frame (after the block entity pass). */
    public static void flushCircles() {
        if (!circlesPending || circles == null) return;
        circlesPending = false;
        try {
            circles.flush();
        } catch (Throwable t) {
            batchFailed = true;
            LogUtils.getLogger().warn("Mahou Familiars: blood circle batching disabled", t);
        }
    }

    /** Draws everything collected since the last flush. */
    public static void flush() {
        if (batch == null) return;
        try {
            batch.flush();
        } catch (Throwable t) {
            batchFailed = true;
            LogUtils.getLogger().warn("Mahou Familiars: Mahou Tsukai render batching disabled", t);
        }
    }

    // ------------------------------------------------------------------ reused render styles

    private static final Map<String, RenderType> STYLES = new HashMap<>();

    /**
     * The int Mahou Tsukai passes in only makes the style's name unique, so one style per texture (and kind) is
     * reused instead.
     */
    public static RenderType cachedStyle(String kind, ResourceLocation texture, boolean flag) {
        return STYLES.get(kind + '|' + texture + '|' + flag);
    }

    public static void storeStyle(String kind, ResourceLocation texture, boolean flag, RenderType type) {
        if (type != null && STYLES.size() < 512) STYLES.putIfAbsent(kind + '|' + texture + '|' + flag, type);
    }

    // ------------------------------------------------------------------ leylines

    private static boolean leyFailed;
    private static MethodHandle leyOrientation;
    private static MethodHandle doRender;
    private static Field renderDistance, renderHeight, leyDistance, leyOffset;

    private static int[] columns = new int[0]; // x, z, flags (bit 0 horizontal, 1 vertical, 2 NE diagonal, 3 NW diagonal)
    private static int columnCount;
    private static long cacheKey = Long.MIN_VALUE;
    private static int cacheDistance = -1, cacheLeyDistance, cacheLeyOffset;

    private static void initLeylines() throws Exception {
        if (doRender != null) return;
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        Class<?> leylines = Class.forName("stepsword.mahoutsukai.effects.Leylines");
        Class<?> shape = Class.forName("stepsword.mahoutsukai.effects.Leylines$LeyLineShape");
        Class<?> renderer = Class.forName("stepsword.mahoutsukai.render.overlay.RenderLeyLines");
        Class<?> config = Class.forName("stepsword.mahoutsukai.config.MTConfig");
        leyOrientation = lookup.findStatic(leylines, "leyOrientation", MethodType.methodType(shape, BlockPos.class));
        renderDistance = config.getField("LEY_RENDER_DISTANCE");
        renderHeight = config.getField("LEY_RENDER_HEIGHT");
        leyDistance = optionalField(config, "LEY_DISTANCE");
        leyOffset = optionalField(config, "LEY_OFFSET");
        doRender = lookup.findStatic(renderer, "doRender", MethodType.methodType(void.class, PoseStack.class,
                double.class, double.class, double.class, float.class, boolean.class, boolean.class, boolean.class, boolean.class));
    }

    private static Field optionalField(Class<?> c, String name) {
        try {
            return c.getField(name);
        } catch (NoSuchFieldException e) {
            return null;
        }
    }

    /**
     * Replaces the leyline loop of {@code RenderLeyLines.leyRender} (after its own dimension / Mystic Eyes checks).
     * @return false to let Mahou Tsukai's own loop run instead (only if something here failed)
     */
    public static boolean leylines(Entity viewer, PoseStack stack, float partialTick) {
        if (leyFailed) return false;
        try {
            initLeylines();
            int dist = renderDistance.getInt(null);
            int height = renderHeight.getInt(null);
            int ld = leyDistance != null ? leyDistance.getInt(null) : 0;
            int lo = leyOffset != null ? leyOffset.getInt(null) : 0;
            BlockPos at = viewer.blockPosition();
            long key = BlockPos.asLong(at.getX(), height, at.getZ());
            if (key != cacheKey || dist != cacheDistance || ld != cacheLeyDistance || lo != cacheLeyOffset) {
                scan(at.getX(), at.getZ(), dist, height);
                cacheKey = key;
                cacheDistance = dist;
                cacheLeyDistance = ld;
                cacheLeyOffset = lo;
            }
            for (int i = 0; i < columnCount; i++) {
                int x = columns[i * 3], z = columns[i * 3 + 1], f = columns[i * 3 + 2];
                doRender.invoke(stack, (double) x, (double) height, (double) z, partialTick,
                        (f & 1) != 0, (f & 2) != 0, (f & 4) != 0, (f & 8) != 0);
            }
            flush();
            return true;
        } catch (Throwable t) {
            leyFailed = true;
            LogUtils.getLogger().warn("Mahou Familiars: leyline render patch disabled", t);
            return false;
        }
    }

    /** Same columns and shapes as Mahou Tsukai's own loop. */
    private static void scan(int px, int pz, int dist, int height) throws Throwable {
        int count = 0;
        int[] out = columns;
        for (int x = px - dist; x < px + dist; x++) {
            for (int z = pz - dist; z < pz + dist; z++) {
                Object shape = leyOrientation.invoke(BlockPos.containing(x, height, z));
                String s = ((Enum<?>) shape).name();
                if (s.equals("NONE")) continue;
                boolean star = s.equals("STAR");
                int f = 0;
                if (star || s.equals("HORIZ")) f |= 1;
                if (star || s.equals("VERT")) f |= 2;
                if (star || s.equals("CROSS") || s.equals("NED")) f |= 4;
                if (star || s.equals("CROSS") || s.equals("NWD")) f |= 8;
                if ((count + 1) * 3 > out.length) out = java.util.Arrays.copyOf(out, Math.max(96, out.length * 2));
                out[count * 3] = x;
                out[count * 3 + 1] = z;
                out[count * 3 + 2] = f;
                count++;
            }
        }
        columns = out;
        columnCount = count;
    }
}
