package com.mtfamiliars.compat;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Familiar level attribute modifiers (1.20.1: UUID-keyed modifiers). */
public final class AttributeCompat {
    private static final UUID HEALTH = UUID.fromString("5b7c1e4a-2f3d-4c8e-9a1b-6d2e0f3a7c01");
    private static final UUID SPEED = UUID.fromString("5b7c1e4a-2f3d-4c8e-9a1b-6d2e0f3a7c02");
    private static final UUID FLY_SPEED = UUID.fromString("5b7c1e4a-2f3d-4c8e-9a1b-6d2e0f3a7c03");

    private AttributeCompat() {}

    public static void applyLevelBonuses(Mob mob, double bonusHealth, double speedBonus) {
        set(mob.getAttribute(Attributes.MAX_HEALTH), HEALTH, "Familiar level health", bonusHealth, AttributeModifier.Operation.ADDITION);
        set(mob.getAttribute(Attributes.MOVEMENT_SPEED), SPEED, "Familiar level speed", speedBonus, AttributeModifier.Operation.MULTIPLY_BASE);
        set(mob.getAttribute(Attributes.FLYING_SPEED), FLY_SPEED, "Familiar level flying speed", speedBonus, AttributeModifier.Operation.MULTIPLY_BASE);
    }

    private static void set(@Nullable AttributeInstance inst, UUID id, String name, double amount, AttributeModifier.Operation op) {
        if (inst == null) return;
        inst.removeModifier(id);
        if (amount != 0) inst.addPermanentModifier(new AttributeModifier(id, name, amount, op));
    }
}
