package com.mtfamiliars.client.od;

import com.mtfamiliars.od.OdStats;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;

import java.util.ArrayDeque;
import java.util.Map;

/**
 * Od Leak glow: everything within a leaking player's sensing range is lit to at least light level 7 (half a
 * torch), blocks and creatures alike. Your own game only: it's how things look, not real light (it doesn't stop
 * monsters spawning or melt snow).
 * <p>
 * The light is worked out per 16x16x16 section (so its edge is blocky, which you won't notice at light 7). Blocks
 * keep their light baked into their section's mesh, so when the lit area changes only the sections that changed
 * are rebuilt, a few each tick (fewer when your frame rate is struggling).
 */
public final class OdLight {
    public static final int LEVEL = 7;

    /** Lit sections (SectionPos longs). Replaced as a whole, so the chunk builder threads can read it any time. */
    private static volatile LongOpenHashSet lit = new LongOpenHashSet();
    private static final ArrayDeque<Long> REBUILD = new ArrayDeque<>();
    private static final LongOpenHashSet QUEUED = new LongOpenHashSet();
    private static int countdown;

    private OdLight() {}

    /** True if this block position is inside someone's Od Leak glow. Thread-safe. */
    public static boolean isLit(BlockPos pos) {
        LongOpenHashSet set = lit;
        return !set.isEmpty() && set.contains(SectionPos.asLong(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4));
    }

    /** Raises a packed light value to at least {@link #LEVEL} block light. */
    public static int brighten(int packed) {
        int block = (packed >> 4) & 0xF;
        return block >= LEVEL ? packed : (packed & ~0xF0) | (LEVEL << 4);
    }

    public static void clear() {
        lit = new LongOpenHashSet();
        REBUILD.clear();
        QUEUED.clear();
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null) {
            if (!lit.isEmpty()) clear();
            return;
        }
        if (--countdown <= 0) {
            countdown = 5; // recompute the lit area 4 times a second
            LongOpenHashSet next = new LongOpenHashSet();
            long now = mc.level.getGameTime();
            for (Map.Entry<Integer, OdClient.Visual> e : OdClient.visuals().entrySet()) {
                OdClient.Visual v = e.getValue();
                if (!v.leaking()) continue;
                Entity ent = mc.level.getEntity(e.getKey());
                if (ent == null) continue;
                double range = OdStats.espRange(Math.round(v.power() * OdStats.CAP_MAHOU));
                double r = Math.min(range, 2.0 + (now - v.leakStart()));
                addSphere(next, ent.getX(), ent.getY() + 1.0, ent.getZ(), r);
            }
            LongOpenHashSet old = lit;
            if (!next.equals(old)) {
                // Rebuild only the sections whose light changed: lit now and not before, or the other way round.
                for (long k : next) if (!old.contains(k)) queue(k);
                for (long k : old) if (!next.contains(k)) queue(k);
                lit = next;
            }
        }
        int budget = OdPerf.scaled(24, 4);
        while (budget-- > 0 && !REBUILD.isEmpty()) {
            long k = REBUILD.poll();
            QUEUED.remove(k);
            mc.levelRenderer.setSectionDirty(SectionPos.x(k), SectionPos.y(k), SectionPos.z(k));
        }
    }

    private static void queue(long k) {
        if (QUEUED.add(k)) REBUILD.add(k);
    }

    /** Every section the sphere touches. */
    private static void addSphere(LongOpenHashSet out, double x, double y, double z, double r) {
        int sx0 = ((int) Math.floor(x - r)) >> 4, sx1 = ((int) Math.floor(x + r)) >> 4;
        int sy0 = ((int) Math.floor(y - r)) >> 4, sy1 = ((int) Math.floor(y + r)) >> 4;
        int sz0 = ((int) Math.floor(z - r)) >> 4, sz1 = ((int) Math.floor(z + r)) >> 4;
        double r2 = r * r;
        for (int sx = sx0; sx <= sx1; sx++) {
            double dx = Math.max(0, Math.max(sx * 16 - x, x - (sx * 16 + 16)));
            for (int sy = sy0; sy <= sy1; sy++) {
                double dy = Math.max(0, Math.max(sy * 16 - y, y - (sy * 16 + 16)));
                for (int sz = sz0; sz <= sz1; sz++) {
                    double dz = Math.max(0, Math.max(sz * 16 - z, z - (sz * 16 + 16)));
                    if (dx * dx + dy * dy + dz * dz <= r2) out.add(SectionPos.asLong(sx, sy, sz));
                }
            }
        }
    }
}
