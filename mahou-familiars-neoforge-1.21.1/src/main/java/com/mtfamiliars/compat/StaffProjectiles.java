package com.mtfamiliars.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Staff of Explosive Od Condensation, AOE mode: Mahou Tsukai's explosive projectile only blows up when it hits
 * something. Flying past the simulation distance it simply froze in mid-air (still drawn, never moving), and in
 * open air it could fly on for a long way. Now it detonates by itself:
 * <ul>
 *   <li>after travelling 50 blocks;</li>
 *   <li>as soon as it's somewhere the server no longer simulates (past simulation distance);</li>
 *   <li>if it stops moving for half a second for any other reason.</li>
 * </ul>
 */
public final class StaffProjectiles {
    private static final String PROJECTILE = "stepsword.mahoutsukai.entity.mahoujin.BeamProjectileEntity";
    public static final double MAX_DISTANCE = 50.0;
    private static final int STUCK_TICKS = 10;

    private static final class Track {
        Vec3 start;
        Vec3 last;
        int still;
    }

    private static final Map<Entity, Track> TRACKED = new WeakHashMap<>();
    private static Method onHit;
    private static boolean failed;

    private StaffProjectiles() {}

    public static void onJoin(Entity e) {
        if (!e.level().isClientSide && e.getClass().getName().equals(PROJECTILE)) TRACKED.put(e, new Track());
    }

    public static void clear() {
        TRACKED.clear();
    }

    /** End of each server level tick. */
    public static void tickLevel(ServerLevel level) {
        if (TRACKED.isEmpty()) return;
        List<Entity> detonate = null;
        for (Iterator<Map.Entry<Entity, Track>> it = TRACKED.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Entity, Track> en = it.next();
            Entity e = en.getKey();
            if (e == null || e.isRemoved()) {
                it.remove();
                continue;
            }
            if (e.level() != level) continue;
            Track t = en.getValue();
            Vec3 pos = e.position();
            if (t.start == null) t.start = pos;
            boolean frozen = !level.isPositionEntityTicking(BlockPos.containing(pos));
            if (t.last != null && pos.distanceToSqr(t.last) < 1.0e-4) t.still++;
            else t.still = 0;
            t.last = pos;
            if (frozen || t.still >= STUCK_TICKS || pos.distanceToSqr(t.start) >= MAX_DISTANCE * MAX_DISTANCE) {
                if (detonate == null) detonate = new ArrayList<>();
                detonate.add(e);
                it.remove();
            }
        }
        if (detonate != null) for (Entity e : detonate) detonate(e);
    }

    /** Blows it up exactly as if it had hit something where it is now. */
    private static void detonate(Entity e) {
        Vec3 at = e.position();
        try {
            if (!failed) {
                if (onHit == null) onHit = e.getClass().getMethod("onHit", HitResult.class);
                onHit.invoke(e, new BlockHitResult(at, Direction.UP, BlockPos.containing(at), false));
            }
        } catch (Throwable t) {
            failed = !(t instanceof java.lang.reflect.InvocationTargetException);
        }
        if (!e.isRemoved()) e.discard();
    }
}
