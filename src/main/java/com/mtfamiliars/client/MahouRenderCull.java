package com.mtfamiliars.client;

import com.mtfamiliars.mixin.BarrierTimesAccessor;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cheap skips for Mahou Tsukai's block entity renderers, checked before Minecraft looks up lighting and sets up the
 * renderer for each one (MahouBlockEntityCullMixin):
 * <ul>
 * <li><b>Tangible Boundary wall blocks:</b> a wall is thousands of block entities, each drawn every frame although
 * it only shows anything for a second after something bumps into that side. Skipped unless a side was just hit.</li>
 * <li><b>Blood circles (mahoujin):</b> Mahou Tsukai draws every circle in range every frame, even behind you
 * (it turns off Minecraft's culling for them). Skipped when the circle is outside the camera's view.</li>
 * </ul>
 */
public final class MahouRenderCull {
    /** This frame's view frustum (from the AFTER_SKY render stage). */
    public static volatile Frustum frustum;

    private static final int OTHER = 0, BARRIER = 1, CIRCLE = 2;
    private static final Map<Class<?>, Integer> KINDS = new ConcurrentHashMap<>();
    /** How long a bumped wall side glows (Mahou Tsukai's own fade time). */
    private static final long FADE = 20;
    /** Circles are drawn a little larger than their block, and some float above it. */
    private static final double CIRCLE_MARGIN = 2.5;

    private MahouRenderCull() {}

    private static int kind(Class<?> c) {
        for (Class<?> k = c; k != null && k != BlockEntity.class; k = k.getSuperclass()) {
            String n = k.getName();
            if (n.equals("stepsword.mahoutsukai.tile.boundary.InvisibleBarrierBlockTileEntity")) return BARRIER;
            if (n.equals("stepsword.mahoutsukai.tile.MahoujinTileEntity")) return CIRCLE;
        }
        return OTHER;
    }

    /** True to skip drawing this block entity this frame. */
    public static boolean skip(BlockEntity be) {
        int kind = KINDS.computeIfAbsent(be.getClass(), MahouRenderCull::kind);
        if (kind == OTHER || be.getLevel() == null) return false;
        if (kind == BARRIER) {
            if (!(be instanceof BarrierTimesAccessor t)) return false;
            long now = be.getLevel().getGameTime();
            long last = Math.max(Math.max(Math.max(t.getMtfTimeN(), t.getMtfTimeE()), Math.max(t.getMtfTimeW(), t.getMtfTimeS())),
                    Math.max(t.getMtfTimeU(), t.getMtfTimeD()));
            return now - last >= FADE;
        }
        Frustum f = frustum;
        return f != null && !f.isVisible(new AABB(be.getBlockPos()).inflate(CIRCLE_MARGIN));
    }
}
