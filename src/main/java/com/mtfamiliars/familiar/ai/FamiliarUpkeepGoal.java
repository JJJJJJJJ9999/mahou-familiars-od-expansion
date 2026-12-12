package com.mtfamiliars.familiar.ai;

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
        if (--timer > 0) return;
        timer = 20;
        if (mob instanceof Warden warden) {
            warden.getBrain().setMemoryWithExpiry(MemoryModuleType.DIG_COOLDOWN, Unit.INSTANCE, 1200L);
            FamiliarContext ctx = FamiliarContext.of(mob);
            if (ctx != null && ctx.owner() != null) warden.clearAnger(ctx.owner());
        }
    }
}
