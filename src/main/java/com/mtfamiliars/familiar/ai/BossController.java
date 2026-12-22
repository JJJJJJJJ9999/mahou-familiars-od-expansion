package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.Config;
import com.mtfamiliars.familiar.FamiliarManager;
import com.mtfamiliars.familiar.MovementMode;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Wither and Ender Dragon familiars. Their vanilla behaviour is hard-coded (random head targets, dragon phases),
 * so while summoned their AI is switched off (NoAI) and this controller drives them every tick instead:
 * familiar targeting (orders / attack logic), follow / stay movement through the air, and their attacks.
 */
public final class BossController {
    private BossController() {}

    private static final class State {
        final FamiliarTargetGoal targeting;
        final FamiliarRegenGoal regen;
        Vec3 velocity = Vec3.ZERO;
        // Dragon fighting pattern: circle the target (breathing fireballs), dive in to tackle and bite, fly on past
        // it, then circle round again.
        int phase = STRAFE;
        int phaseTicks;
        double orbit = Double.NaN;
        Vec3 passDir = Vec3.ZERO;
        LivingEntity fighting;

        State(Mob mob) {
            targeting = new FamiliarTargetGoal(mob);
            regen = new FamiliarRegenGoal(mob);
        }
    }

    private static final Map<Mob, State> STATES = new WeakHashMap<>();

    private static final int STRAFE = 0, CHARGE = 1, PASS = 2;
    private static final double ORBIT_RADIUS = 20.0, ORBIT_HEIGHT = 10.0;
    private static final double ORBIT_SPEED = 0.045; // radians per tick: one lap every ~7 seconds
    private static final int STRAFE_MIN = 70, STRAFE_MAX = 130, CHARGE_MAX = 60, PASS_TICKS = 25;
    private static final double CRUISE = 0.9, CHARGE_SPEED = 1.9; // blocks per tick (before level bonus)

    public static boolean isBoss(Entity e) {
        return e instanceof WitherBoss || e instanceof EnderDragon;
    }

    /** Called when a boss familiar joins the world. */
    public static void setup(Mob boss) {
        // The Wither's AI is switched off outright. The dragon's can't be: with NoAI set, the client stops moving
        // it, animating its wings and placing its body parts, so it looked frozen where it was summoned (and never
        // seemed to follow or come back when called). Instead its vanilla flight is skipped (EnderDragonFamiliarMixin).
        boss.setNoAi(!(boss instanceof EnderDragon));
        boss.setNoGravity(true);
        boss.setDeltaMovement(Vec3.ZERO);
        if (boss instanceof EnderDragon dragon) keepHoverHere(dragon);
    }

    private static java.lang.reflect.Field hoverTarget;

    /**
     * Outside a boss fight a dragon sits in vanilla's "hover" phase, which remembers where hovering began and pulls
     * the dragon back to that spot every tick. That undid all of our movement (the dragon looked frozen and never
     * reached anything). Forgetting the spot every tick makes the dragon hover wherever we just moved it.
     */
    private static void keepHoverHere(EnderDragon dragon) {
        net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhaseManager phases = dragon.getPhaseManager();
        if (phases.getCurrentPhase().getPhase() != net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase.HOVERING) {
            phases.setPhase(net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase.HOVERING);
        }
        Object phase = phases.getCurrentPhase();
        try {
            if (hoverTarget == null) {
                for (java.lang.reflect.Field f : phase.getClass().getDeclaredFields()) {
                    if (f.getType() == Vec3.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        hoverTarget = f;
                        break;
                    }
                }
            }
            if (hoverTarget != null) hoverTarget.set(phase, null);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Runs at the start of every entity tick.
     * @return true if the entity was removed and the rest of its tick must be skipped
     */
    public static boolean onEntityTick(Entity e) {
        if (e.level().isClientSide || !(e instanceof Mob boss) || !isBoss(boss)) return false;
        if (!FamiliarManager.isSummonedFamiliar(boss) || FamiliarManager.isGhost(boss)) return false;
        if (boss instanceof EnderDragon && boss.isDeadOrDying()) {
            // A summoned dragon skips the death animation, which would award ~12000 XP each time.
            boss.discard();
            return true;
        }
        if (!boss.isAlive()) return false;
        if (boss instanceof EnderDragon dragon) keepHoverHere(dragon); // also while ridden / experienced
        // Being flown in Experience or ridden: the flight code moves it.
        if (FamiliarManager.getPossession(boss.getUUID()) != null || boss.isVehicle()) return false;
        FamiliarContext ctx = FamiliarContext.of(boss);
        if (ctx == null) return false;
        if (boss.isNoAi() == boss instanceof EnderDragon) setup(boss);

        State s = STATES.computeIfAbsent(boss, State::new);
        FamiliarCombat.tick(boss);
        s.targeting.tick();
        if (s.regen.canUse()) s.regen.tick();

        LivingEntity target = FamiliarCombat.getTarget(boss);
        if (!FamiliarCombat.isValidTarget(boss, target, ctx.ownerId())) target = null;

        Vec3 dest;
        double speed;
        boolean faceTarget = target != null;
        if (boss instanceof EnderDragon dragon && target != null && ctx.record().movement != MovementMode.STAY) {
            dest = dragonAttackRun(dragon, s, target);
            speed = s.phase == CHARGE ? CHARGE_SPEED : CRUISE;
            faceTarget = s.phase == CHARGE;
        } else {
            if (target == null) {
                s.phase = STRAFE;
                s.fighting = null;
            }
            dest = destination(boss, ctx, target);
            speed = boss instanceof EnderDragon ? CRUISE : 0.45;
        }
        move(boss, s, dest, target, speed, faceTarget, s.phase == CHARGE);

        if (target != null) FamiliarCombat.tryAttack(boss, target);
        if (boss instanceof WitherBoss wither) {
            // Side heads only look at the familiar's target (they no longer pick random victims).
            int id = target != null ? target.getId() : 0;
            wither.setAlternativeTarget(1, id);
            wither.setAlternativeTarget(2, id);
        }
        return false;
    }

    @Nullable
    private static Vec3 destination(Mob boss, FamiliarContext ctx, @Nullable LivingEntity target) {
        boolean dragon = boss instanceof EnderDragon;
        if (ctx.record().movement == MovementMode.STAY) return null; // hover in place (still attacks)
        if (target != null) {
            Vec3 away = horizontal(boss.position().subtract(target.position()), dragon ? 16.0 : 8.0);
            return target.position().add(away).add(0, dragon ? 10.0 : 4.0, 0);
        }
        if (ctx.record().movement == MovementMode.FOLLOW && ctx.ownerNearby()) {
            Entity anchor = FamiliarManager.followAnchor(ctx.owner());
            if (anchor == null || anchor.level() != boss.level()) return null;
            Vec3 behind = horizontal(boss.position().subtract(anchor.position()), dragon ? 12.0 : 3.0);
            return anchor.position().add(behind).add(0, dragon ? 10.0 : 3.0, 0);
        }
        return null;
    }

    /** Where the dragon flies this tick while fighting (see State). */
    private static Vec3 dragonAttackRun(EnderDragon dragon, State s, LivingEntity target) {
        if (s.fighting != target) {
            s.fighting = target;
            s.phase = STRAFE;
            s.phaseTicks = 0;
            s.orbit = Double.NaN;
        }
        s.phaseTicks++;
        Vec3 tp = target.position();
        switch (s.phase) {
            case CHARGE -> {
                // Dive straight at it; the bite (FamiliarCombat) and the wings' buffet land as the head arrives.
                if (dragon.head.distanceTo(target) <= 5.0 || s.phaseTicks > CHARGE_MAX) {
                    s.phase = PASS;
                    s.phaseTicks = 0;
                    Vec3 dir = tp.subtract(dragon.position()).multiply(1, 0, 1);
                    s.passDir = dir.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : dir.normalize();
                } else {
                    return target.getEyePosition();
                }
            }
            case PASS -> {
                // Carry on past the target and climb, like a real swoop.
                if (s.phaseTicks > PASS_TICKS) {
                    s.phase = STRAFE;
                    s.phaseTicks = 0;
                    s.orbit = Double.NaN;
                } else {
                    return tp.add(s.passDir.scale(ORBIT_RADIUS)).add(0, ORBIT_HEIGHT, 0);
                }
            }
            default -> {
                int strafeFor = STRAFE_MIN + Math.floorMod(dragon.getId() * 31 + (int) (dragon.level().getGameTime() / 200), STRAFE_MAX - STRAFE_MIN);
                if (s.phaseTicks > strafeFor) {
                    s.phase = CHARGE;
                    s.phaseTicks = 0;
                    dragon.playSound(SoundEvents.ENDER_DRAGON_GROWL, 3.0f, 0.9f);
                    return target.getEyePosition();
                }
            }
        }
        // Circling: pick up the orbit from wherever the dragon is, then sweep round.
        if (Double.isNaN(s.orbit)) {
            Vec3 rel = dragon.position().subtract(tp);
            s.orbit = Math.atan2(rel.z, rel.x);
        }
        s.orbit += ORBIT_SPEED;
        return tp.add(Math.cos(s.orbit) * ORBIT_RADIUS, ORBIT_HEIGHT, Math.sin(s.orbit) * ORBIT_RADIUS);
    }

    private static Vec3 horizontal(Vec3 v, double length) {
        Vec3 h = new Vec3(v.x, 0, v.z);
        if (h.lengthSqr() < 1.0E-4) h = new Vec3(1, 0, 0);
        return h.normalize().scale(length);
    }

    private static void move(Mob boss, State s, @Nullable Vec3 dest, @Nullable LivingEntity target, double speed,
                             boolean faceTarget, boolean diving) {
        boolean dragon = boss instanceof EnderDragon;
        Vec3 wish = Vec3.ZERO;
        if (dest != null) {
            if (dragon && !diving && boss.level() instanceof ServerLevel level) {
                // Keep the dragon above the terrain (it destroys blocks it flies through).
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(dest.x), Mth.floor(dest.z));
                if (dest.y < ground + 6) dest = new Vec3(dest.x, ground + 6, dest.z);
            }
            Vec3 to = dest.subtract(boss.position());
            double dist = to.length();
            double far = Config.FOLLOW_TELEPORT_DISTANCE.get() * 2.0;
            if (dist > far) {
                // Fell far behind: catch up instantly.
                boss.moveTo(dest.x, dest.y, dest.z, boss.getYRot(), boss.getXRot());
                s.velocity = Vec3.ZERO;
                return;
            }
            double max = speed * com.mtfamiliars.familiar.FamiliarLevels.speedMultiplier(
                    com.mtfamiliars.familiar.FamiliarLevels.levelOf(boss));
            if (dist > 0.75) wish = to.scale(Math.min(max, dist * 0.12) / dist);
        }
        s.velocity = s.velocity.lerp(wish, diving ? 0.3 : 0.2);
        boss.move(MoverType.SELF, s.velocity);
        boss.setDeltaMovement(Vec3.ZERO);
        boss.resetFallDistance();

        // Face the target, or the direction of travel.
        Vec3 look = faceTarget && target != null ? target.position().subtract(boss.position()) : s.velocity;
        if (look.horizontalDistanceSqr() > 1.0E-3) {
            float yaw = (float) (Mth.atan2(look.z, look.x) * (180.0 / Math.PI)) - 90.0f;
            setFacing(boss, yaw);
        }
    }

    /** A summoned Ender Dragon familiar (server side only). */
    public static boolean isFamiliarDragon(EnderDragon dragon) {
        return !dragon.level().isClientSide && FamiliarManager.isSummonedFamiliar(dragon) && !FamiliarManager.isGhost(dragon);
    }

    /**
     * Who a familiar dragon's wings and head may hit as it flies: only what it's fighting, never you, your other
     * familiars, its rider or bystanders.
     */
    public static void filterDragonVictims(EnderDragon dragon, java.util.List<Entity> victims) {
        if (!isFamiliarDragon(dragon)) return;
        LivingEntity target = FamiliarCombat.getTarget(dragon);
        try {
            victims.removeIf(v -> v != target);
        } catch (UnsupportedOperationException ignored) {
        }
    }

    /** The dragon model faces the opposite way to its yaw. */
    public static void setFacing(Mob boss, float yaw) {
        float y = boss instanceof EnderDragon ? yaw + 180.0f : yaw;
        boss.setYRot(y);
        boss.setYHeadRot(y);
        boss.yBodyRot = y;
    }
}
