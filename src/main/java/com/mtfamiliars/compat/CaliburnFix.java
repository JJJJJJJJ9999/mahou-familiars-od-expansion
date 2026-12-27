package com.mtfamiliars.compat;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Caliburn's melee hits (left click) always land. Some creatures are hit and knocked back by Caliburn but lose no
 * health: their own damage rules or caps throw away a hit that large. After each Caliburn swing the addon checks the
 * creature one tick later; if it was hit (knocked back or flinched) but its health didn't go down, the hit's damage
 * is taken straight off its health, and it dies normally (loot, death events) if that's enough.
 * Players are left alone, so shields and PvP rules still apply.
 */
public final class CaliburnFix {
    private record Swing(LivingEntity target, float health, int hurtTime, float damage, long tick) {}

    private static final Map<UUID, Swing> PENDING = new ConcurrentHashMap<>();

    private CaliburnFix() {}

    private static boolean isCaliburn(ItemStack stack) {
        if (stack.isEmpty()) return false;
        ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.getNamespace().equals("mahoutsukai") && id.getPath().equals("caliburn");
    }

    /** Before a melee swing (AttackEntityEvent). */
    public static void onAttack(Player player, Entity target) {
        if (!(player instanceof ServerPlayer sp) || !isCaliburn(sp.getMainHandItem())) return;
        if (!(target instanceof LivingEntity living) || target instanceof Player || target instanceof ArmorStand) return;
        if (!living.isAlive() || living.isInvulnerable()) return;
        if (com.mtfamiliars.familiar.FamiliarManager.isFamiliarOf(target, sp.getUUID())) return; // your own familiars
        float s = sp.getAttackStrengthScale(0.5f);
        if (s < 0.9f) return; // only full swings, like a proper hit
        float damage = (float) sp.getAttributeValue(Attributes.ATTACK_DAMAGE) * (0.2f + s * s * 0.8f);
        if (!(damage > 0f) || Float.isInfinite(damage)) return;
        PENDING.put(sp.getUUID(), new Swing(living, living.getHealth() + living.getAbsorptionAmount(), living.hurtTime,
                damage, sp.serverLevel().getGameTime()));
    }

    /** End of the player's tick: did the swing do anything? */
    public static void tick(ServerPlayer sp) {
        if (PENDING.isEmpty()) return;
        Swing sw = PENDING.get(sp.getUUID());
        if (sw == null) return;
        long now = sp.serverLevel().getGameTime();
        if (now == sw.tick()) return; // the swing is handled after this tick; check on the next one
        PENDING.remove(sp.getUUID());
        LivingEntity t = sw.target();
        if (now - sw.tick() > 3 || !t.isAlive() || t.isRemoved() || t.level() != sp.level()) return;
        float health = t.getHealth() + t.getAbsorptionAmount();
        if (health < sw.health() - 0.01f) return; // it took damage normally
        boolean wasHit = (t.hurtTime > 0 && t.hurtTime >= sw.hurtTime()) || t.hurtMarked || t.hasImpulse;
        if (!wasHit) return; // not actually hit (missed, blocked, out of reach)
        float absorb = Math.min(t.getAbsorptionAmount(), sw.damage());
        t.setAbsorptionAmount(t.getAbsorptionAmount() - absorb);
        float left = t.getHealth() - (sw.damage() - absorb);
        if (left > 0f) {
            t.setHealth(left);
        } else {
            t.setHealth(0f);
            if (t.getHealth() <= 0f) t.die(sp.damageSources().playerAttack(sp));
        }
    }
}
