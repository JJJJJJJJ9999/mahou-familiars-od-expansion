package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.Config;
import com.mtfamiliars.familiar.AttackMode;
import com.mtfamiliars.familiar.FamiliarManager;
import com.mtfamiliars.familiar.MovementMode;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * Picks the familiar's target according to its attack logic:
 * NEUTRAL - only the entity the owner signalled; DEFENSIVE - only entities that attacked the owner;
 * AGGRESSIVE - every hostile mob nearby (and anything attacking the owner).
 */
public class FamiliarTargetGoal extends net.minecraft.world.entity.ai.goal.Goal implements FamiliarGoal {
    private static final double SCAN_RANGE = 16.0;
    private static final double LEASH = 32.0;

    private final Mob mob;
    private int timer;

    public FamiliarTargetGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        return FamiliarContext.of(mob) != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void tick() {
        if (--timer > 0) return;
        timer = 5;
        FamiliarContext ctx = FamiliarContext.of(mob);
        if (ctx == null) return;
        if (ctx.possessed()) {
            if (FamiliarCombat.getTarget(mob) != null) FamiliarCombat.setTarget(mob, null);
            return;
        }
        ServerLevel level = (ServerLevel) mob.level();
        UUID owner = ctx.ownerId();
        long now = level.getGameTime();
        LivingEntity current = FamiliarCombat.getTarget(mob);
        boolean currentOk = valid(ctx, current);

        // An explicit attack order (signal key) wins. Neutral familiars only ever attack orders; with
        // "ordersOverrideAttackLogic" Defensive and Aggressive familiars obey orders too.
        AttackMode mode = ctx.record().attack;
        if (mode == AttackMode.NEUTRAL || Config.ORDERS_OVERRIDE_ATTACK_LOGIC.get()) {
            LivingEntity ordered = FamiliarManager.orderedTarget(level, owner);
            if (validOrder(ctx, ordered)) {
                if (ordered != current) FamiliarCombat.setTarget(mob, ordered);
                else FamiliarCombat.keepAngry(mob);
                return;
            }
        }

        LivingEntity next = switch (mode) {
            case NEUTRAL -> null;
            case DEFENSIVE -> {
                if (currentOk && FamiliarManager.hasAttacked(owner, current, now)) yield current;
                yield nearest(ctx, FamiliarManager.recentAttackers(level, owner));
            }
            case AGGRESSIVE -> {
                if (currentOk && (isHostile(current) || FamiliarManager.hasAttacked(owner, current, now))) yield current;
                LivingEntity attacker = nearest(ctx, FamiliarManager.recentAttackers(level, owner));
                if (attacker != null) yield attacker;
                List<LivingEntity> hostiles = level.getEntitiesOfClass(LivingEntity.class,
                        mob.getBoundingBox().inflate(SCAN_RANGE), e -> isHostile(e) && !FamiliarManager.isSummonedFamiliar(e));
                yield nearest(ctx, hostiles);
            }
        };
        if (next != current) FamiliarCombat.setTarget(mob, next);
        else FamiliarCombat.keepAngry(mob);
    }

    private static boolean isHostile(LivingEntity e) {
        return e instanceof Enemy && !(e instanceof Player);
    }

    /** Ordered targets ignore the follow leash (you can order an attack on something far away). */
    private boolean validOrder(FamiliarContext ctx, @Nullable LivingEntity t) {
        if (!FamiliarCombat.isValidTarget(mob, t, ctx.ownerId())) return false;
        return ctx.record().movement != MovementMode.STAY || mob.distanceToSqr(t) <= 20 * 20;
    }

    private boolean valid(FamiliarContext ctx, @Nullable LivingEntity t) {
        if (!FamiliarCombat.isValidTarget(mob, t, ctx.ownerId())) return false;
        // Stood down with the signal key on empty air: leave it alone unless it attacks the owner again.
        if (FamiliarManager.isStoodDown(ctx.ownerId(), t, mob.level().getGameTime())) return false;
        // Following familiars do not chase targets too far away from their owner.
        if (ctx.record().movement == MovementMode.FOLLOW && ctx.ownerNearby() && t.distanceToSqr(ctx.owner()) > LEASH * LEASH) return false;
        // Staying familiars only consider what they could reach without moving much.
        return ctx.record().movement != MovementMode.STAY || mob.distanceToSqr(t) <= 20 * 20;
    }

    @Nullable
    private LivingEntity nearest(FamiliarContext ctx, List<LivingEntity> candidates) {
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            if (!valid(ctx, e)) continue;
            double d = mob.distanceToSqr(e);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }
}
