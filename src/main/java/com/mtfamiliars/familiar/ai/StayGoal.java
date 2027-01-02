package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.familiar.MovementMode;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** "Stay": hold position. Still attacks targets that are within reach of any of its attacks. */
public class StayGoal extends Goal implements FamiliarGoal {
    private final Mob mob;

    public StayGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        FamiliarContext ctx = FamiliarContext.of(mob);
        return ctx != null && !ctx.possessed() && ctx.record().movement == MovementMode.STAY;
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
        FamiliarCombat.stopMoving(mob);
    }

    @Override
    public void tick() {
        mob.getNavigation().stop();
        FamiliarContext ctx = FamiliarContext.of(mob);
        if (ctx == null) return;
        LivingEntity t = FamiliarCombat.getTarget(mob);
        if (!FamiliarCombat.isValidTarget(mob, t, ctx.ownerId())) return;
        FamiliarCombat.reassertTarget(mob);
        mob.getLookControl().setLookAt(t, 30f, 30f);
        FamiliarCombat.tryAttack(mob, t);
    }
}
