package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.od.OdStats;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraftforge.common.ForgeMod;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Forge 1.20.1: writes Od flow bonuses straight into the player's base attributes. Jump height, safe fall distance
 * and mining speed have no attribute in 1.20.1 and are handled by events instead (see OdEvents).
 */
public final class OdAttributes {
    private OdAttributes() {}

    /**
     * Lifts vanilla's hard limits so Od values fit: armour above 30 (and above the 20 points vanilla damage maths
     * uses, see OdManager), toughness above 20 and knockback above 5.
     */
    public static void raiseCaps() {
        raise(Attributes.ARMOR, 1024.0);
        raise(Attributes.ARMOR_TOUGHNESS, 1024.0);
        raise(Attributes.ATTACK_KNOCKBACK, 1024.0);
    }

    private static void raise(Attribute attribute, double max) {
        if (!(attribute instanceof RangedAttribute ranged)) return;
        double current = ranged.getMaxValue();
        if (current >= max) return;
        try {
            for (Field f : RangedAttribute.class.getDeclaredFields()) {
                if (f.getType() != double.class || Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                if (f.getDouble(ranged) == current) {
                    f.setDouble(ranged, max);
                    return;
                }
            }
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.warn("Could not raise the limit of attribute {}", attribute.getDescriptionId(), t);
        }
    }

    /** Applies Od bonuses as base values, or puts vanilla's player defaults back when {@code s} is null. */
    public static void apply(ServerPlayer p, @Nullable OdStats s) {
        // Keep the same health percentage when Od changes your max health (30/60 -> 10/20 and back).
        float oldMax = p.getMaxHealth();
        float oldHealth = p.getHealth();
        set(p, Attributes.ATTACK_DAMAGE, s == null ? OdStats.DEF_ATTACK_DAMAGE : s.attackDamage());
        set(p, Attributes.ATTACK_KNOCKBACK, s == null ? OdStats.DEF_KNOCKBACK : s.knockback());
        set(p, Attributes.ATTACK_SPEED, s == null ? OdStats.DEF_ATTACK_SPEED : s.attackSpeed());
        set(p, Attributes.MOVEMENT_SPEED, s == null ? OdStats.DEF_MOVE_SPEED : s.moveSpeed());
        set(p, Attributes.MAX_HEALTH, s == null ? OdStats.DEF_MAX_HEALTH : s.maxHealth());
        set(p, Attributes.ARMOR, s == null ? OdStats.DEF_ARMOR : s.armor());
        set(p, Attributes.ARMOR_TOUGHNESS, s == null ? OdStats.DEF_TOUGHNESS : s.toughness());
        set(p, ForgeMod.SWIM_SPEED.get(), s == null ? OdStats.DEF_SWIM_SPEED : s.swimSpeed());
        // Forge 1.20.1 only has a step height *addition* on top of vanilla's 0.6.
        set(p, ForgeMod.STEP_HEIGHT_ADDITION.get(), s == null ? 0.0 : s.stepHeight() - OdStats.DEF_STEP);
        float newMax = p.getMaxHealth();
        if (Math.abs(newMax - oldMax) > 1.0e-3f && oldMax > 0f && p.isAlive()) {
            p.setHealth(Math.max(0.5f, Math.min(newMax, oldHealth / oldMax * newMax)));
        } else if (p.getHealth() > newMax) {
            p.setHealth(newMax);
        }
    }

    private static void set(ServerPlayer p, Attribute attribute, double value) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst != null && Math.abs(inst.getBaseValue() - value) > 1.0e-6) inst.setBaseValue(value);
    }
}
