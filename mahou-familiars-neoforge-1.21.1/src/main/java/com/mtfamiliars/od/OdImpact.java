package com.mtfamiliars.od;

import com.mtfamiliars.compat.MahouCompat;
import com.mtfamiliars.familiar.FamiliarManager;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Od flow impacts: the shockwave of a bare-fist punch and the crater of a hard landing. */
public final class OdImpact {
    /** Max mahou where punch shockwaves begin, and where they reach full size. */
    public static final int SHOCKWAVE_START = 5_000;
    public static final int SHOCKWAVE_FULL = 20_000;
    /** Shockwave radius (blocks) at full size. */
    public static final double SHOCKWAVE_MAX_RADIUS = 10.0;
    /** Share of the punch damage the shockwave deals to everything else it hits. */
    public static final float SHOCKWAVE_DAMAGE_SHARE = 0.15f;
    /** Falls shorter than this leave no crater. */
    public static final float LANDING_MIN_FALL = 5.0f;
    public static final double LANDING_MAX_RADIUS = 16.0;

    private OdImpact() {}

    /**
     * Bare-fist punch at full strength (attack cooldown recharged), from 5,000 max mahou: a shockwave around the
     * target that knocks everything back and hurts it a little. Bigger and louder the more max mahou you have.
     */
    public static void onPunch(ServerPlayer p, Entity target) {
        if (!p.getMainHandItem().isEmpty() || p.getAttackStrengthScale(0.5f) < 0.9f) return;
        if (OdManager.activeStats(p) == null) return;
        OdCrater.onPunchEntity(p, target);
        int max = MahouCompat.getMaxMahou(p);
        if (max < SHOCKWAVE_START) return;
        double t = Math.min(1.0, (max - SHOCKWAVE_START) / (double) (SHOCKWAVE_FULL - SHOCKWAVE_START));
        double radius = 2.0 + (SHOCKWAVE_MAX_RADIUS - 2.0) * t;
        ServerLevel level = p.serverLevel();
        Vec3 c = target.position().add(0, target.getBbHeight() * 0.5, 0);

        float dmg = (float) (p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * SHOCKWAVE_DAMAGE_SHARE);
        double push = 0.6 + 1.6 * t;
        UUID me = p.getUUID();
        for (Entity e : level.getEntities(p, target.getBoundingBox().inflate(radius), x -> x instanceof LivingEntity && x.isAlive())) {
            if (e instanceof ArmorStand || spared(p, me, e)) continue;
            double dist = e.position().distanceTo(target.position());
            if (dist > radius) continue;
            double falloff = 1.0 - dist / (radius + 1.0);
            Vec3 dir = e.position().subtract(target.position()).multiply(1, 0, 1);
            if (dir.lengthSqr() < 1.0e-4) dir = p.getLookAngle().multiply(1, 0, 1);
            dir = dir.normalize();
            e.push(dir.x * push * falloff, 0.25 + 0.35 * t * falloff, dir.z * push * falloff);
            e.hurtMarked = true;
            if (e != target && dmg > 0) e.hurt(level.damageSources().playerAttack(p), dmg * (float) falloff);
        }

        // ring of dust and air blasts, and a boom that grows with the shockwave
        int count = (int) (12 + radius * 6);
        for (int i = 0; i < count; i++) {
            double a = i * (Math.PI * 2 / count);
            level.sendParticles(ParticleTypes.CLOUD, c.x + Math.cos(a) * radius * 0.6, c.y - 0.4, c.z + Math.sin(a) * radius * 0.6,
                    1, Math.cos(a) * 0.3, 0.02, Math.sin(a) * 0.3, 0.15);
        }
        level.sendParticles(t > 0.6 ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, (float) (0.4 + 1.6 * t), (float) (1.5 - 0.7 * t));
        level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, (float) (0.8 + t), 0.7f);
    }

    /** Your own familiars, pets and (without PvP) other players aren't hurt by your shockwave. */
    private static boolean spared(ServerPlayer p, UUID me, Entity e) {
        if (FamiliarManager.familiarEntityIds(me).contains(e.getUUID())) return true;
        if (e instanceof OwnableEntity own && me.equals(own.getOwnerUUID())) return true;
        return e instanceof Player other && !p.canHarmPlayer(other);
    }

    /**
     * Landing with Od flow on: a crater under you, wider the further you fell (5 blocks = small dent, 64+ blocks =
     * 16 blocks across each way).
     */
    public static void onLand(ServerPlayer p, float distance) {
        if (distance < LANDING_MIN_FALL || p.isSpectator() || p.getAbilities().flying || p.isFallFlying()) return;
        if (OdManager.activeStats(p) == null) return;
        double radius = Math.min(LANDING_MAX_RADIUS, 1.0 + (distance - LANDING_MIN_FALL) / 4.0);
        if (radius < 1.5) return;
        OdCrater.landing(p, radius);
        ServerLevel level = p.serverLevel();
        double t = radius / LANDING_MAX_RADIUS;
        level.sendParticles(t > 0.5 ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION, p.getX(), p.getY(), p.getZ(), 1, 0, 0, 0, 0);
        int count = (int) (10 + radius * 5);
        for (int i = 0; i < count; i++) {
            double a = i * (Math.PI * 2 / count);
            level.sendParticles(ParticleTypes.CLOUD, p.getX() + Math.cos(a) * radius, p.getY() + 0.2, p.getZ() + Math.sin(a) * radius,
                    1, Math.cos(a) * 0.2, 0.05, Math.sin(a) * 0.2, 0.1);
        }
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, (float) (0.6 + 1.4 * t), (float) (1.2 - 0.5 * t));
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, (float) (0.4 + 0.6 * t), 0.5f);
    }
}
