package com.mtfamiliars.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.Level;

/** Projectile constructors that differ between Minecraft versions (1.20.1 variant). */
public final class Projectiles {
    private Projectiles() {}

    public static void largeFireball(Level level, LivingEntity owner, double dx, double dy, double dz, int power, double x, double y, double z) {
        LargeFireball fireball = new LargeFireball(level, owner, dx, dy, dz, power);
        fireball.setPos(x, y, z);
        level.addFreshEntity(fireball);
    }

    public static void smallFireball(Level level, LivingEntity owner, double dx, double dy, double dz, double x, double y, double z) {
        SmallFireball fireball = new SmallFireball(level, owner, dx, dy, dz);
        fireball.setPos(x, y, z);
        level.addFreshEntity(fireball);
    }

    public static void dragonFireball(Level level, LivingEntity owner, double dx, double dy, double dz, double x, double y, double z) {
        DragonFireball fireball = new DragonFireball(level, owner, dx, dy, dz);
        fireball.setPos(x, y, z);
        level.addFreshEntity(fireball);
    }

    /** Undead mobs are healed by harming potions (1.20.1: MobType). */
    public static boolean isUndead(LivingEntity entity) {
        return entity.getMobType() == MobType.UNDEAD;
    }
}
