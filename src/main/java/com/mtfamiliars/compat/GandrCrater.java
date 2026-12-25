package com.mtfamiliars.compat;

import com.mtfamiliars.Config;
import com.mtfamiliars.od.OdCrater;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Mahou Tsukai's Gandr blasts a pyramid crater where it hits (see GandrImpactMixin). Its size follows the caster's
 * max mahou: 1 block at first, growing to a 10x10 pyramid at 10,000 max mahou. The crater points along the shot.
 */
public final class GandrCrater {
    public static final int FULL_SIZE = 10;
    public static final int FULL_MAHOU = 10_000;

    private static final Set<Entity> DONE = Collections.newSetFromMap(new WeakHashMap<>());
    private static Method getCasterUUID;

    private GandrCrater() {}

    // ------------------------------------------------------------------ damage floor

    /** Gandr's damage while its hit is being dealt (NaN otherwise), per thread (client and server share a JVM). */
    private static final ThreadLocal<Float> HIT_DAMAGE = ThreadLocal.withInitial(() -> Float.NaN);
    public static final float FLOOR = 10f;
    public static final float CAP = 100f;

    public static void beginHit(Object gandr) {
        try {
            HIT_DAMAGE.set(gandr.getClass().getField("damage").getFloat(gandr));
        } catch (Throwable t) {
            HIT_DAMAGE.set(Float.NaN);
        }
    }

    public static void endHit() {
        HIT_DAMAGE.set(Float.NaN);
    }

    /**
     * Gandr stays capped at 100 damage. But against something tough enough to survive 100 (more than 100 health),
     * whose armour or resistances cut the hit below 10, it still deals its real damage up to 10.
     * @return the damage to deal (unchanged if no floor applies)
     */
    public static float damageFloor(net.minecraft.world.entity.LivingEntity target, float dealt) {
        float hitDamage = HIT_DAMAGE.get();
        if (Float.isNaN(hitDamage) || dealt >= FLOOR) return dealt;
        if (target.getHealth() + target.getAbsorptionAmount() <= CAP) return dealt;
        return Math.max(dealt, Math.min(FLOOR, hitDamage));
    }

    public static int sizeFor(int maxMahou) {
        return Math.max(1, Math.min(FULL_SIZE, (int) Math.round(FULL_SIZE * (double) maxMahou / FULL_MAHOU)));
    }

    public static void onHit(Object gandr, HitResult hit) {
        if (!(gandr instanceof Entity e) || !(e.level() instanceof ServerLevel level)) return;
        if (hit == null || hit.getType() == HitResult.Type.MISS || !Config.GANDR_CRATERS.get()) return;
        if (!DONE.add(e)) return; // one crater per Gandr
        try {
            if (getCasterUUID == null) getCasterUUID = e.getClass().getMethod("getCasterUUID");
            UUID casterId = (UUID) getCasterUUID.invoke(e);
            ServerPlayer caster = casterId == null ? null : level.getServer().getPlayerList().getPlayer(casterId);
            if (caster == null) return; // protection checks need the caster
            int size = sizeFor(MahouCompat.getMaxMahou(caster));
            BlockPos origin;
            Direction into;
            if (hit instanceof BlockHitResult bh) {
                origin = bh.getBlockPos();
                into = bh.getDirection().getOpposite();
            } else {
                Vec3 at = hit.getLocation();
                origin = BlockPos.containing(at);
                Vec3 v = e.getDeltaMovement();
                into = v.lengthSqr() > 1.0e-4 ? Direction.getNearest(v.x, v.y, v.z) : Direction.DOWN;
            }
            OdCrater.gandr(caster, level, origin, into, size);
        } catch (Throwable ignored) {
        }
    }
}
