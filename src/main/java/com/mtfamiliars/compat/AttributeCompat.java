package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jetbrains.annotations.Nullable;

/** Familiar level attribute modifiers (1.21.1: id-keyed modifiers). */
public final class AttributeCompat {
    private static final ResourceLocation HEALTH = MahouFamiliars.id("level_health");
    private static final ResourceLocation SPEED = MahouFamiliars.id("level_speed");
    private static final ResourceLocation FLY_SPEED = MahouFamiliars.id("level_flying_speed");

    private AttributeCompat() {}

    public static void applyLevelBonuses(Mob mob, double bonusHealth, double speedBonus) {
        set(mob.getAttribute(Attributes.MAX_HEALTH), HEALTH, bonusHealth, AttributeModifier.Operation.ADD_VALUE);
        set(mob.getAttribute(Attributes.MOVEMENT_SPEED), SPEED, speedBonus, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        set(mob.getAttribute(Attributes.FLYING_SPEED), FLY_SPEED, speedBonus, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
    }

    private static void set(@Nullable AttributeInstance inst, ResourceLocation id, double amount, AttributeModifier.Operation op) {
        if (inst == null) return;
        inst.removeModifier(id);
        if (amount != 0) inst.addPermanentModifier(new AttributeModifier(id, amount, op));
    }
}
