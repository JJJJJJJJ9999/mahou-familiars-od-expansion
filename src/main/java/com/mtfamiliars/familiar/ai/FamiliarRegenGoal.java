package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.Config;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;

import java.util.EnumSet;

/**
 * Summoned familiars slowly heal while out of combat (by default only in the Overworld).
 * Uses no goal flags, so it runs alongside every other goal.
 */
public class FamiliarRegenGoal extends Goal implements FamiliarGoal {
    /** Ticks since the familiar last took damage / had a target before healing resumes. */
    private static final int OUT_OF_COMBAT_TICKS = 100;

    private final Mob mob;
    private int counter;
    private int calmTicks;

    public FamiliarRegenGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        return Config.PASSIVE_HEAL_AMOUNT.get() > 0 && FamiliarContext.of(mob) != null;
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
        boolean inCombat = FamiliarCombat.getTarget(mob) != null || mob.hurtTime > 0 || mob.getLastDamageSource() != null;
        calmTicks = inCombat ? 0 : calmTicks + 1;
        if (++counter < Config.PASSIVE_HEAL_INTERVAL.get()) return;
        counter = 0;
        if (calmTicks < OUT_OF_COMBAT_TICKS) return;
        if (Config.PASSIVE_HEAL_OVERWORLD_ONLY.get() && mob.level().dimension() != Level.OVERWORLD) return;
        if (mob.getHealth() < mob.getMaxHealth()) {
            mob.heal(Config.PASSIVE_HEAL_AMOUNT.get().floatValue());
        }
    }
}
