package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.familiar.FamiliarManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Fireballs from an Ender Dragon familiar. They used to burst against the dragon's own head or neck the moment they
 * were breathed (so the breath cloud hung around the dragon and hurt nothing). Now they fly through the dragon, you
 * and your familiars, and where they land they also hurt everything close by straight away, not only through the
 * lingering breath cloud.
 */
public final class DragonBreath {
    public static final float SPLASH_DAMAGE = 12.0f;
    private static final double SPLASH_XZ = 4.0, SPLASH_Y = 2.5;

    private DragonBreath() {}

    /** @return true to let the fireball fly on instead of bursting on what it touched. */
    public static boolean onImpact(Projectile projectile, HitResult hit) {
        if (!(projectile instanceof DragonFireball fireball) || !(fireball.getOwner() instanceof EnderDragon dragon)) return false;
        UUID owner = FamiliarManager.getOwner(dragon);
        if (owner == null) return false;
        if (hit instanceof EntityHitResult eh) {
            Entity e = eh.getEntity();
            if (e instanceof EnderDragonPart part) e = part.parentMob;
            if (e == dragon || isFriend(e, owner)) return true; // pass through
        }
        if (fireball.level() instanceof ServerLevel level) splash(level, fireball, dragon, owner, hit.getLocation());
        return false;
    }

    private static boolean isFriend(Entity e, UUID owner) {
        if (e.getUUID().equals(owner) || FamiliarManager.isFamiliarOf(e, owner)) return true;
        return e.getVehicle() != null && FamiliarManager.isFamiliarOf(e.getVehicle(), owner); // its rider
    }

    private static void splash(ServerLevel level, DragonFireball fireball, EnderDragon dragon, UUID owner, Vec3 at) {
        AABB box = new AABB(at.x - SPLASH_XZ, at.y - SPLASH_Y, at.z - SPLASH_XZ, at.x + SPLASH_XZ, at.y + SPLASH_Y, at.z + SPLASH_XZ);
        for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            if (v == dragon || isFriend(v, owner)) continue;
            v.hurt(level.damageSources().indirectMagic(fireball, dragon), SPLASH_DAMAGE);
        }
    }
}
