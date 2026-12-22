package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.familiar.FamiliarManager;
import com.mtfamiliars.familiar.PossessionInput;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** "Experience": while a player remote-controls this familiar, their input drives it. */
public class PossessedGoal extends Goal implements FamiliarGoal {
    private final Mob mob;

    public PossessedGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return FamiliarManager.getPossession(mob.getUUID()) != null;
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
        mob.getNavigation().stop();
        FamiliarCombat.setTarget(mob, null);
    }

    @Override
    public void tick() {
        PossessionInput in = FamiliarManager.getPossession(mob.getUUID());
        if (in == null) return;
        if (in.attackCooldown > 0) in.attackCooldown--;

        boolean stale = mob.level().getGameTime() - in.lastUpdate > 10;
        float forward = stale ? 0 : in.forward;
        float strafe = stale ? 0 : in.strafe;
        boolean jump = !stale && in.jump;
        boolean sneak = !stale && in.sneak;

        mob.setYRot(in.yaw);
        mob.setYHeadRot(in.yaw);
        mob.setXRot(in.pitch);
        mob.getNavigation().stop();

        boolean flyer = mob instanceof FlyingMob || mob.getMoveControl() instanceof FlyingMoveControl
                || mob.getNavigation() instanceof FlyingPathNavigation;

        if (flyer) {
            Vec3 dir = Vec3.ZERO;
            if (forward != 0) dir = dir.add(Vec3.directionFromRotation(in.pitch, in.yaw).scale(forward));
            if (strafe != 0) dir = dir.add(Vec3.directionFromRotation(0, in.yaw - 90f).scale(strafe));
            if (jump) dir = dir.add(0, 1, 0);
            if (sneak) dir = dir.add(0, -1, 0);
            if (dir.lengthSqr() > 1.0E-4) {
                Vec3 t = mob.position().add(dir.normalize().scale(2.5));
                mob.getMoveControl().setWantedPosition(t.x, t.y, t.z, 1.0);
            }
        } else {
            if (forward != 0 || strafe != 0) {
                // setWantedPosition only to set the speed modifier, strafe() then overrides the operation.
                mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 1.0);
                mob.getMoveControl().strafe(forward, strafe);
            }
            if (jump) mob.getJumpControl().jump();
        }
    }
}
