package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.familiar.MovementMode;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** Chases the familiar's current target and attacks it with whatever attacks this mob has. */
public class FamiliarAttackGoal extends Goal implements FamiliarGoal {
    private final Mob mob;
    private int repath;

    public FamiliarAttackGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        FamiliarContext ctx = FamiliarContext.of(mob);
        if (ctx == null || ctx.possessed() || ctx.record().movement == MovementMode.STAY) return false;
        if (FamiliarAI.usesNativeAI(mob)) return false; // its own attack / spell goals fight the target
        return FamiliarCombat.isValidTarget(mob, FamiliarCombat.getTarget(mob), ctx.ownerId());
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        repath = 0;
    }

    @Override
    public void stop() {
        FamiliarCombat.stopMoving(mob);
    }

    @Override
    public void tick() {
        LivingEntity t = FamiliarCombat.getTarget(mob);
        if (t == null) return;
        FamiliarCombat.reassertTarget(mob);
        mob.getLookControl().setLookAt(t, 30f, 30f);
        double keep = FamiliarCombat.keepDistance(mob, t);
        boolean see = mob.getSensing().hasLineOfSight(t);
        if (keep > 0 && see && mob.distanceTo(t) <= keep) {
            FamiliarCombat.stopMoving(mob); // ranged: hold position and shoot
        } else if (--repath <= 0) {
            repath = 10;
            FamiliarCombat.moveTowards(mob, t, 1.25);
        }
        FamiliarCombat.tryAttack(mob, t);
    }
}
