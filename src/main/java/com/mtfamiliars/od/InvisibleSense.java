package com.mtfamiliars.od;

import com.mtfamiliars.network.Network;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Od Leak against true invisibility. Your own game finds every creature it knows about, invisible or not (see
 * LeakDetector). Some kinds of invisibility (from other mods, or Mahou Tsukai's Presence Concealment on some
 * setups) keep the creature off your game entirely, so the server also looks, twice a second, for invisible
 * creatures within your sensing range and tells your game where they are. Only invisible ones, so it stays cheap.
 */
public final class InvisibleSense {
    private InvisibleSense() {}

    public static void scan(ServerPlayer p, OdData d) {
        double r = Math.min(OdStats.espRange(d.lastMaxMahou), 2.0 + d.leakTicks);
        AABB box = p.getBoundingBox().inflate(r);
        double r2 = r * r;
        List<LivingEntity> found = new ArrayList<>();
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, box, InvisibleSense::hidden)) {
            if (e == p || e.distanceToSqr(p) > r2) continue;
            found.add(e);
            if (found.size() >= OdProtocol.MAX_SCAN) break;
        }
        float radius = (float) r;
        Network.sendOd(p, OdProtocol.build(OdProtocol.S_LEAK_SCAN, b -> {
            b.writeFloat(radius);
            b.writeVarInt(found.size());
            for (LivingEntity e : found) {
                b.writeVarInt(e.getId());
                b.writeFloat((float) e.getX());
                b.writeFloat((float) e.getY());
                b.writeFloat((float) e.getZ());
                b.writeFloat(e.getBbHeight());
                b.writeInt(colour(e));
            }
        }));
    }

    /** Invisible by the vanilla flag, or under any effect whose name says invisibility (modded ones included). */
    private static boolean hidden(LivingEntity e) {
        if (!e.isAlive() || e.isSpectator() || e instanceof ArmorStand) return false;
        if (e.isInvisible()) return true;
        for (MobEffectInstance fx : e.getActiveEffects()) {
            ResourceLocation id = BuiltInRegistries.MOB_EFFECT.getKey(fx.getEffect().value());
            if (id != null && (id.getPath().contains("invis") || id.getPath().contains("conceal"))) return true;
        }
        return false;
    }

    private static int colour(LivingEntity e) {
        if (e instanceof Player) return OdManager.COLOR_PLAYER;
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        if (key != null && !key.getNamespace().equals("minecraft")) return OdManager.COLOR_MODDED;
        if (e instanceof NeutralMob) return e instanceof Mob m && m.isAggressive() ? OdManager.COLOR_ENEMY : OdManager.COLOR_NEUTRAL;
        if (e instanceof Enemy) return OdManager.COLOR_ENEMY;
        return OdManager.COLOR_PEACEFUL;
    }
}
