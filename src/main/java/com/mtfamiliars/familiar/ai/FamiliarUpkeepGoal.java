package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.familiar.MovementMode;

import net.minecraft.util.Unit;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.warden.Warden;

import java.util.EnumSet;

/**
 * Runs every tick for every summoned familiar (no goal flags, so alongside everything else):
 * ticks attack cooldowns / charged special attacks, and stops vanilla behaviour that would remove a familiar
 * or turn it on its owner (an idle Warden digs back into the ground, which deletes it).
 */
public class FamiliarUpkeepGoal extends Goal implements FamiliarGoal {
    private final Mob mob;
    private int timer;

    public FamiliarUpkeepGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.noneOf(Flag.class));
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
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        FamiliarCombat.tick(mob);
        if (FamiliarAI.usesNativeAI(mob)) syncNativeTarget();
        if (--timer > 0) return;
        timer = 20;
        if (mob instanceof Warden warden) {
            warden.getBrain().setMemoryWithExpiry(MemoryModuleType.DIG_COOLDOWN, Unit.INSTANCE, 1200L);
            FamiliarContext ctx = FamiliarContext.of(mob);
            if (ctx != null && ctx.owner() != null) warden.clearAnger(ctx.owner());
        }
    }

    /**
     * Modded familiars fight with their own AI, so every tick their own target (and brain attack memory) is set to
     * exactly the familiar's target: the one you ordered or the attack logic chose, or nothing.
     */
    private void syncNativeTarget() {
        FamiliarContext ctx = FamiliarContext.of(mob);
        if (ctx == null || ctx.possessed()) return;
        net.minecraft.world.entity.LivingEntity t = FamiliarCombat.getTarget(mob);
        if (ctx.record().movement != MovementMode.STAY && FamiliarCombat.isValidTarget(mob, t, ctx.ownerId())) {
            FamiliarCombat.reassertTarget(mob);
        } else {
            if (mob.getTarget() != null) mob.setTarget(null);
            mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
    }
}
