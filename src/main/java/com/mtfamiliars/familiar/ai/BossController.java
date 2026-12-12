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

        State(Mob mob) {
            targeting = new FamiliarTargetGoal(mob);
            regen = new FamiliarRegenGoal(mob);
        }
    }

    private static final Map<Mob, State> STATES = new WeakHashMap<>();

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

        Vec3 dest = destination(boss, ctx, target);
        move(boss, s, dest, target);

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

    private static Vec3 horizontal(Vec3 v, double length) {
        Vec3 h = new Vec3(v.x, 0, v.z);
        if (h.lengthSqr() < 1.0E-4) h = new Vec3(1, 0, 0);
        return h.normalize().scale(length);
    }

    private static void move(Mob boss, State s, @Nullable Vec3 dest, @Nullable LivingEntity target) {
        boolean dragon = boss instanceof EnderDragon;
        Vec3 wish = Vec3.ZERO;
        if (dest != null) {
            if (dragon && boss.level() instanceof ServerLevel level) {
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
            double max = (dragon ? 0.9 : 0.45) * com.mtfamiliars.familiar.FamiliarLevels.speedMultiplier(
                    com.mtfamiliars.familiar.FamiliarLevels.levelOf(boss));
            if (dist > 0.75) wish = to.scale(Math.min(max, dist * 0.12) / dist);
        }
        s.velocity = s.velocity.lerp(wish, 0.2);
        boss.move(MoverType.SELF, s.velocity);
        boss.setDeltaMovement(Vec3.ZERO);
        boss.resetFallDistance();

        // Face the target, or the direction of travel.
        Vec3 look = target != null ? target.position().subtract(boss.position()) : s.velocity;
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
