package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.od.OdStats;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.neoforge.common.NeoForgeMod;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** NeoForge 1.21.1: writes Od flow bonuses straight into the player's base attributes. */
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

    private static void raise(Holder<Attribute> holder, double max) {
        if (!(holder.value() instanceof RangedAttribute ranged)) return;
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
            MahouFamiliars.LOGGER.warn("Could not raise the limit of attribute {}", ranged.getDescriptionId(), t);
        }
    }

    /** Applies Od bonuses as base values, or puts vanilla's player defaults back when {@code s} is null. */
    public static void apply(ServerPlayer p, @Nullable OdStats s) {
        // Keep the same health percentage when Od changes your max health (30/60 -> 10/20 and back).
        float oldMax = p.getMaxHealth();
        float oldHealth = p.getHealth();
        set(p, Attributes.ATTACK_DAMAGE, s == null ? OdStats.DEF_ATTACK_DAMAGE : s.attackDamage());
        set(p, Attributes.BLOCK_BREAK_SPEED, s == null ? OdStats.DEF_BREAK_SPEED : s.breakSpeed());
        set(p, Attributes.ATTACK_KNOCKBACK, s == null ? OdStats.DEF_KNOCKBACK : s.knockback());
        set(p, Attributes.ATTACK_SPEED, s == null ? OdStats.DEF_ATTACK_SPEED : s.attackSpeed());
        set(p, Attributes.JUMP_STRENGTH, s == null ? 0.42 : s.jumpVelocity());
        set(p, Attributes.SAFE_FALL_DISTANCE, s == null ? OdStats.DEF_SAFE_FALL : s.safeFall());
        set(p, Attributes.FALL_DAMAGE_MULTIPLIER, s == null ? OdStats.DEF_FALL_MULT : s.fallMultiplier());
        set(p, Attributes.MOVEMENT_SPEED, s == null ? OdStats.DEF_MOVE_SPEED : s.moveSpeed());
        set(p, NeoForgeMod.SWIM_SPEED, s == null ? OdStats.DEF_SWIM_SPEED : s.swimSpeed());
        set(p, Attributes.STEP_HEIGHT, s == null ? OdStats.DEF_STEP : s.stepHeight());
        set(p, Attributes.MAX_HEALTH, s == null ? OdStats.DEF_MAX_HEALTH : s.maxHealth());
        set(p, Attributes.ARMOR, s == null ? OdStats.DEF_ARMOR : s.armor());
        set(p, Attributes.ARMOR_TOUGHNESS, s == null ? OdStats.DEF_TOUGHNESS : s.toughness());
        float newMax = p.getMaxHealth();
        if (Math.abs(newMax - oldMax) > 1.0e-3f && oldMax > 0f && p.isAlive()) {
            p.setHealth(Math.max(0.5f, Math.min(newMax, oldHealth / oldMax * newMax)));
        } else if (p.getHealth() > newMax) {
            p.setHealth(newMax);
        }
    }

    private static void set(ServerPlayer p, Holder<Attribute> attribute, double value) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst != null && Math.abs(inst.getBaseValue() - value) > 1.0e-6) inst.setBaseValue(value);
    }
}
