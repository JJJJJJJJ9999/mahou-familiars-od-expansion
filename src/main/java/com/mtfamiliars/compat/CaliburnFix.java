package com.mtfamiliars.compat;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Caliburn's melee hits (left click), and every melee hit while your Od flow is on (empty hand, tool, block or
 * anything else in hand), always land on creatures. Some creatures ignore most of Caliburn's hits (no
 * knockback, damage only now and then): their damage rules, caps or hit cooldown throw the hit away.
 * <ul>
 * <li>Before the swing, the creature's hit cooldown is cleared, so a hit right after another isn't swallowed.</li>
 * <li>The swing then goes through Minecraft as normal (crits, enchantments, sweeps, knockback).</li>
 * <li>At the end of that server tick, if the creature lost no health, the hit is forced: its damage (scaled by how
 * charged the swing was, as normal) comes straight off its health, absorption hearts first, it's knocked back
 * and flinches, and it dies normally (loot, death events) if that's enough.</li>
 * </ul>
 * A shield that blocks the hit still blocks it. Players are left to the normal rules (armour, shields, PvP), and so
 * are your own familiars and armour stands.
 */
public final class CaliburnFix {
    private record Swing(ServerPlayer player, LivingEntity target, float health, float damage, float yaw) {}

    private static final List<Swing> PENDING = new ArrayList<>();

    private CaliburnFix() {}

    private static boolean isCaliburn(ItemStack stack) {
        if (stack.isEmpty()) return false;
        ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.getNamespace().equals("mahoutsukai") && id.getPath().equals("caliburn");
    }

    /** Od flow on: your punches and swings with anything in hand (or nothing) hit as surely as Caliburn's. */
    private static boolean odFlow(ServerPlayer sp) {
        try {
            return com.mtfamiliars.od.OdManager.get(sp).flow;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Before a melee swing (AttackEntityEvent, after other mods had their say). */
    public static void onAttack(Player player, Entity target) {
        if (!(player instanceof ServerPlayer sp)) return;
        if (!isCaliburn(sp.getMainHandItem()) && !odFlow(sp)) return;
        if (!(target instanceof LivingEntity living) || target instanceof Player || target instanceof ArmorStand) return;
        if (!living.isAlive() || living.isInvulnerable()) return;
        if (com.mtfamiliars.familiar.FamiliarManager.isFamiliarOf(target, sp.getUUID())) return; // your own familiars
        DamageSource src = sp.damageSources().playerAttack(sp);
        if (living.isDamageSourceBlocked(src)) return; // a raised shield facing you blocks it, as always
        float s = sp.getAttackStrengthScale(0.5f);
        float damage = (float) sp.getAttributeValue(Attributes.ATTACK_DAMAGE) * (0.2f + s * s * 0.8f);
        if (!(damage > 0f) || Float.isInfinite(damage)) return;
        living.invulnerableTime = 0; // don't let the last hit's cooldown swallow this one
        PENDING.add(new Swing(sp, living, living.getHealth() + living.getAbsorptionAmount(), damage, sp.getYRot()));
    }

    /** End of the server tick: every Caliburn swing this tick has been handled by Minecraft by now. */
    public static void afterTick() {
        if (PENDING.isEmpty()) return;
        List<Swing> list = new ArrayList<>(PENDING);
        PENDING.clear();
        for (Swing sw : list) {
            LivingEntity t = sw.target();
            ServerPlayer p = sw.player();
            if (!t.isAlive() || t.isRemoved() || t.level() != p.level()) continue;
            float health = t.getHealth() + t.getAbsorptionAmount();
            if (health < sw.health() - 0.01f) continue; // the hit did damage normally
            force(p, t, sw.damage(), sw.yaw());
        }
    }

    private static void force(ServerPlayer p, LivingEntity t, float damage, float yaw) {
        DamageSource src = p.damageSources().playerAttack(p);
        t.setLastHurtByPlayer(p);
        t.setLastHurtByMob(p);
        float absorb = Math.min(t.getAbsorptionAmount(), damage);
        t.setAbsorptionAmount(t.getAbsorptionAmount() - absorb);
        float left = t.getHealth() - (damage - absorb);
        // knockback and the red flinch, like a normal hit
        double rad = yaw * (Math.PI / 180.0);
        t.knockback(0.5, Math.sin(rad), -Math.cos(rad));
        t.hurtMarked = true;
        t.hurtDuration = 10;
        t.hurtTime = 10;
        if (t.level() instanceof net.minecraft.server.level.ServerLevel sl) sl.broadcastDamageEvent(t, src);
        if (left > 0f) {
            t.setHealth(left);
        } else {
            t.setHealth(0f);
            if (t.getHealth() <= 0f) t.die(src);
        }
    }
}
