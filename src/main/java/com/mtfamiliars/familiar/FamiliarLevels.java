package com.mtfamiliars.familiar;

import com.mtfamiliars.Config;
import com.mtfamiliars.compat.AttributeCompat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Familiar levels 1-15, earned with XP from kills.
 * Each level adds max HP (up to +40), damage on every attack (+5% per level, +70% at 15)
 * and movement / flying speed (+2% per level, +28% at 15).
 */
public final class FamiliarLevels {
    public static final int MAX_LEVEL = 15;
    public static final double MAX_BONUS_HEALTH = 40.0;
    public static final double DAMAGE_PER_LEVEL = 0.05;
    public static final double SPEED_PER_LEVEL = 0.02;
    /** Copy of the familiar's level on the entity itself, for quick lookups during combat. */
    public static final String TAG_LEVEL = "mtf_level";

    private FamiliarLevels() {}

    /** XP needed to go from this level to the next. */
    public static int xpToNext(int level) {
        return level >= MAX_LEVEL ? 0 : 10 * level + 10;
    }

    public static int xpForKill(LivingEntity victim) {
        double base = Math.max(1.0, victim.getMaxHealth() / 2.0);
        return (int) Math.max(1, Math.round(base * Config.FAMILIAR_XP_MULTIPLIER.get()));
    }

    /** Adds XP; returns how many levels were gained. */
    public static int addXp(FamiliarRecord r, int amount) {
        if (r.level >= MAX_LEVEL) return 0;
        int gained = 0;
        r.xp += amount;
        while (r.level < MAX_LEVEL && r.xp >= xpToNext(r.level)) {
            r.xp -= xpToNext(r.level);
            r.level++;
            gained++;
        }
        if (r.level >= MAX_LEVEL) r.xp = 0;
        return gained;
    }

    public static double bonusHealth(int level) {
        return MAX_BONUS_HEALTH * (clamp(level) - 1) / (MAX_LEVEL - 1);
    }

    public static double damageMultiplier(int level) {
        return 1.0 + DAMAGE_PER_LEVEL * (clamp(level) - 1);
    }

    public static double speedMultiplier(int level) {
        return 1.0 + SPEED_PER_LEVEL * (clamp(level) - 1);
    }

    private static int clamp(int level) {
        return Math.max(1, Math.min(MAX_LEVEL, level));
    }

    /** Level stored on the entity (1 for anything that isn't a levelled familiar). */
    public static int levelOf(Entity e) {
        int l = e.getPersistentData().getInt(TAG_LEVEL);
        return l <= 0 ? 1 : l;
    }

    /** Applies the HP / speed bonuses of a level to a familiar entity. */
    public static void apply(Mob mob, int level) {
        mob.getPersistentData().putInt(TAG_LEVEL, clamp(level));
        float before = mob.getMaxHealth();
        AttributeCompat.applyLevelBonuses(mob, bonusHealth(level), speedMultiplier(level) - 1.0);
        if (mob.getHealth() > mob.getMaxHealth()) mob.setHealth(mob.getMaxHealth());
        float gainedMax = mob.getMaxHealth() - before;
        if (gainedMax > 0 && mob.isAlive()) mob.heal(gainedMax);
    }
}
