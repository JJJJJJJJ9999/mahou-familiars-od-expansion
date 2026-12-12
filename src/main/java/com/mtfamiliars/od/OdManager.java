package com.mtfamiliars.od;

import com.mtfamiliars.compat.MahouCompat;
import com.mtfamiliars.compat.OdAttributes;
import com.mtfamiliars.familiar.FamiliarManager;
import com.mtfamiliars.item.OdTalismanItem;
import com.mtfamiliars.network.Network;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** Server side of Od flow: settings, base attributes, regen, Mana Leak scans and syncing. */
public final class OdManager {
    private static final Map<UUID, OdData> DATA = new HashMap<>();

    /** Mana Leak glow colours. */
    public static final int COLOR_MODDED = 0xAA33FF;
    public static final int COLOR_PEACEFUL = 0x55FF55;
    public static final int COLOR_NEUTRAL = 0xFFFFFF;
    public static final int COLOR_ENEMY = 0xFF3333;
    public static final int COLOR_PLAYER = 0x4F7BFF;

    /** Set by the client so shared code (jump, mining speed) can read the local player's Od stats. */
    public static Function<Player, OdStats> clientStats = p -> null;

    private OdManager() {}

    public static OdData get(ServerPlayer p) {
        return DATA.computeIfAbsent(p.getUUID(), k -> OdData.load(p));
    }

    /** The Od bonuses this player has right now, or null if Od flow is off. Works on both sides. */
    @Nullable
    public static OdStats activeStats(Player p) {
        if (p.level().isClientSide) return clientStats.apply(p);
        if (!(p instanceof ServerPlayer sp)) return null;
        OdData d = get(sp);
        if (!d.active()) return null;
        int max = d.lastMaxMahou >= 0 ? d.lastMaxMahou : MahouCompat.getMaxMahou(sp);
        return new OdStats(max, d.alloc);
    }

    // ------------------------------------------------------------------ lifecycle

    public static void onLogin(ServerPlayer p) {
        DATA.remove(p.getUUID());
        OdData d = get(p);
        d.lastMaxMahou = MahouCompat.getMaxMahou(p);
        applyAttributes(p, d, true);
        sendSelf(p, d);
        broadcastVisual(p, d);
    }

    public static void onRespawn(ServerPlayer p) {
        OdData d = get(p);
        d.lastExhaustion = -1;
        applyAttributes(p, d, true);
        sendSelf(p, d);
        broadcastVisual(p, d);
    }

    public static void onLogout(ServerPlayer p) {
        OdData d = DATA.remove(p.getUUID());
        if (d != null) d.save(p);
    }

    public static void onStartTracking(ServerPlayer tracker, Entity target) {
        if (target instanceof ServerPlayer other) {
            Network.sendOd(tracker, OdProtocol.visual(other.getId(), get(other)));
        }
    }

    public static void clearRuntime() {
        DATA.clear();
    }

    // ------------------------------------------------------------------ ticking

    public static void tick(ServerPlayer p) {
        OdData d = get(p);
        if (p.tickCount % 20 == 0) slowTick(p, d);
        if (!d.active() || !p.isAlive()) return;
        OdStats stats = new OdStats(d.lastMaxMahou, d.alloc);
        refundHunger(p, d, stats.hungerReduction());
        if (d.mode == LeakMode.LEAK) {
            d.leakTicks++;
            // Big leaks cover a huge area: scan them half as often (still twice a second's worth of updates).
            int every = OdStats.leakRadius(d.lastMaxMahou) > 128 ? 20 : 10;
            if (d.leakTicks % every == 1) leakScan(p, d);
        }
    }

    private static void slowTick(ServerPlayer p, OdData d) {
        int max = MahouCompat.getMaxMahou(p);
        boolean changed = max != d.lastMaxMahou;
        d.lastMaxMahou = max;
        if (d.active() || d.applied) applyAttributes(p, d, false);
        if (changed) {
            sendSelf(p, d);
            broadcastVisual(p, d); // Od Leak reach depends on max mahou
        }

        if (d.active() && p.isAlive()) {
            OdStats s = new OdStats(max, d.alloc);
            d.mahouCarry += s.mahouRegen();
            int add = (int) d.mahouCarry;
            if (add > 0) {
                d.mahouCarry -= add;
                MahouCompat.addMahou(p, add);
            }
            double heal = s.healthRegen();
            if (heal > 0 && p.getHealth() < p.getMaxHealth() && p.getFoodData().getFoodLevel() >= 7) {
                p.heal((float) heal);
            }
        }

        // Owner-only familiar glow: tell the client which entities are its familiars.
        Set<UUID> ids = FamiliarManager.familiarEntityIds(p.getUUID());
        int hash = ids.hashCode() * 31 + ids.size();
        if (hash != d.lastGlowHash) {
            d.lastGlowHash = hash;
            Network.sendOd(p, OdProtocol.familiarGlow(ids));
        }
    }

    /** Puts our base attribute values on the player (flow on) or back to vanilla (flow off). */
    private static void applyAttributes(ServerPlayer p, OdData d, boolean force) {
        if (d.lastMaxMahou < 0) d.lastMaxMahou = MahouCompat.getMaxMahou(p);
        if (d.active()) {
            OdAttributes.apply(p, new OdStats(d.lastMaxMahou, d.alloc));
            if (!d.applied) {
                d.applied = true;
                d.save(p);
            }
        } else if (d.applied || force) {
            if (d.applied) OdAttributes.apply(p, null);
            if (d.applied) {
                d.applied = false;
                d.save(p);
            }
        }
    }

    /** Head: a share of the hunger (exhaustion) gained since last tick is given back. */
    private static void refundHunger(ServerPlayer p, OdData d, double reduction) {
        if (reduction <= 0) {
            d.lastExhaustion = -1;
            return;
        }
        CompoundTag t = new CompoundTag();
        p.getFoodData().addAdditionalSaveData(t);
        float ex = t.getFloat("foodExhaustionLevel");
        if (d.lastExhaustion >= 0 && ex > d.lastExhaustion) {
            float reduced = d.lastExhaustion + (float) ((ex - d.lastExhaustion) * (1.0 - reduction));
            t.putFloat("foodExhaustionLevel", reduced);
            p.getFoodData().readAdditionalSaveData(t);
            ex = reduced;
        }
        d.lastExhaustion = ex;
    }

    // ------------------------------------------------------------------ Mana Leak

    private static void leakScan(ServerPlayer p, OdData d) {
        double max = OdStats.leakRadius(d.lastMaxMahou);
        double radius = Math.min(max, 2.0 + d.leakTicks); // expands ~20 blocks a second up to the limit
        double r2 = radius * radius;
        AABB box = p.getBoundingBox().inflate(radius);
        List<Entity> found = p.serverLevel().getEntities(p, box, e -> e instanceof LivingEntity && e.isAlive()
                && !(e instanceof ArmorStand) && !e.isSpectator() && e.distanceToSqr(p) <= r2);
        found.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
        List<Entity> hits = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        for (Entity e : found) {
            if (hits.size() >= OdProtocol.MAX_SCAN) break;
            int c = leakColour(p, e);
            if (c < 0) continue;
            hits.add(e);
            colours.add(c);
        }
        final double r = radius;
        Network.sendOd(p, OdProtocol.build(OdProtocol.S_LEAK_SCAN, b -> {
            b.writeFloat((float) r);
            b.writeVarInt(hits.size());
            for (int i = 0; i < hits.size(); i++) {
                Entity e = hits.get(i);
                b.writeVarInt(e.getId());
                b.writeFloat((float) e.getX());
                b.writeFloat((float) e.getY());
                b.writeFloat((float) e.getZ());
                b.writeFloat(e.getBbHeight());
                b.writeInt(colours.get(i));
            }
        }));
    }

    private static void sendEmptyScan(ServerPlayer p) {
        Network.sendOd(p, OdProtocol.build(OdProtocol.S_LEAK_SCAN, b -> {
            b.writeFloat(0f);
            b.writeVarInt(0);
        }));
    }

    /** Colour a Mana Leak reveals this entity with, or -1 to keep it hidden. */
    private static int leakColour(ServerPlayer viewer, Entity e) {
        if (e instanceof Player other) {
            // Players hiding their Od ("No Leakage") can't be detected.
            if (other instanceof ServerPlayer sp && get(sp).mode == LeakMode.NONE) return -1;
            return COLOR_PLAYER;
        }
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        if (key != null && key.getNamespace().equals("mahou_familiars")) return -1; // body stand-ins
        if (key != null && !key.getNamespace().equals("minecraft")) return COLOR_MODDED;
        if (e instanceof NeutralMob n) return n.isAngryAt(viewer) ? COLOR_ENEMY : COLOR_NEUTRAL;
        if (e instanceof Enemy) return COLOR_ENEMY;
        return COLOR_PEACEFUL;
    }

    // ------------------------------------------------------------------ syncing

    public static void sendSelf(ServerPlayer p, OdData d) {
        Network.sendOd(p, OdProtocol.self(d, d.lastMaxMahou));
    }

    public static void broadcastVisual(ServerPlayer p, OdData d) {
        Network.sendOdTrackingAndSelf(p, OdProtocol.visual(p.getId(), d));
    }

    private static void changed(ServerPlayer p, OdData d) {
        d.save(p);
        applyAttributes(p, d, false);
        sendSelf(p, d);
        broadcastVisual(p, d);
    }

    // ------------------------------------------------------------------ actions

    public static void setFlow(ServerPlayer p, boolean on) {
        OdData d = get(p);
        if (d.flow == on) return;
        d.flow = on;
        d.leakTicks = 0;
        d.lastExhaustion = -1;
        if (!on) sendEmptyScan(p);
        changed(p, d);
        p.displayClientMessage(Component.translatable(on ? "msg.mahou_familiars.od_flow_on" : "msg.mahou_familiars.od_flow_off")
                .withStyle(on ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY), true);
    }

    public static void setAllocation(ServerPlayer p, OdAllocation alloc) {
        OdData d = get(p);
        if (d.alloc.equals(alloc)) return;
        d.alloc = alloc;
        changed(p, d);
    }

    public static void setMode(ServerPlayer p, LeakMode mode) {
        OdData d = get(p);
        d.mode = mode;
        d.leakTicks = 0;
        if (mode != LeakMode.LEAK) sendEmptyScan(p);
        // Contained / Leak push Od through the body, which switches Od flow on.
        if (mode != LeakMode.NONE && !d.flow) {
            setFlow(p, true);
        } else {
            changed(p, d);
        }
        p.displayClientMessage(Component.translatable("msg.mahou_familiars.od_mode", Component.translatable(mode.langKey()))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    public static void handle(ServerPlayer p, byte[] data) {
        FriendlyByteBuf buf = OdProtocol.read(data);
        try {
            int kind = buf.readUnsignedByte();
            switch (kind) {
                case OdProtocol.C_TOGGLE_FLOW -> setFlow(p, !get(p).flow);
                case OdProtocol.C_SET_ALLOC -> {
                    OdAllocation a = OdProtocol.readAlloc(buf);
                    if (a.valid()) {
                        setAllocation(p, a);
                    } else {
                        p.displayClientMessage(Component.translatable("msg.mahou_familiars.od_over").withStyle(ChatFormatting.RED), true);
                        sendSelf(p, get(p));
                    }
                }
                case OdProtocol.C_SET_MODE -> setMode(p, LeakMode.byId(buf.readUnsignedByte()));
                case OdProtocol.C_SET_COLOUR -> {
                    OdData d = get(p);
                    d.colour = buf.readInt() & 0xFFFFFF;
                    d.save(p);
                    sendSelf(p, d);
                    broadcastVisual(p, d);
                }
                case OdProtocol.C_TALISMAN_LOAD -> loadTalisman(p, buf.readBoolean() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
                case OdProtocol.C_TALISMAN_RENAME -> {
                    InteractionHand hand = buf.readBoolean() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                    String name = buf.readUtf(OdProtocol.MAX_NAME * 4);
                    ItemStack stack = p.getItemInHand(hand);
                    if (stack.getItem() instanceof OdTalismanItem) {
                        OdTalismanItem.rename(stack, name.length() > OdProtocol.MAX_NAME ? name.substring(0, OdProtocol.MAX_NAME) : name);
                    }
                }
                default -> {}
            }
        } catch (RuntimeException ignored) {
            // malformed packet: ignore
        } finally {
            buf.release();
        }
    }

    /** Talisman: right-click saves the current allocation into it. */
    public static void saveTalisman(ServerPlayer p, ItemStack stack) {
        OdData d = get(p);
        OdTalismanItem.writeAlloc(stack, d.alloc);
        p.displayClientMessage(Component.translatable("msg.mahou_familiars.talisman_saved", d.alloc.shortString())
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /** Talisman: left-click loads the allocation stored in it. */
    public static void loadTalisman(ServerPlayer p, InteractionHand hand) {
        ItemStack stack = p.getItemInHand(hand);
        if (!(stack.getItem() instanceof OdTalismanItem)) return;
        OdAllocation a = OdTalismanItem.readAlloc(stack);
        if (a == null) {
            p.displayClientMessage(Component.translatable("msg.mahou_familiars.talisman_empty").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        setAllocation(p, a);
        p.displayClientMessage(Component.translatable("msg.mahou_familiars.talisman_loaded", stack.getHoverName(), a.shortString())
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    // ------------------------------------------------------------------ event helpers (both versions)

    /** Fall damage: extra safe distance and lower damage multiplier from the legs. Returns {distance, multiplier}. */
    public static float[] adjustFall(Player p, float distance, float multiplier) {
        OdStats s = activeStats(p);
        if (s == null) return null;
        float extra = (float) (s.safeFall() - OdStats.DEF_SAFE_FALL);
        return new float[]{Math.max(0f, distance - extra), multiplier * (float) s.fallMultiplier()};
    }

    /**
     * Damage taken by a player before armour: head resistances, and armour working past vanilla's 20-point cap.
     * Returns the new damage amount.
     */
    public static float adjustIncomingDamage(Player p, float amount, boolean bypassesArmor, boolean poison, boolean frost) {
        OdStats s = activeStats(p);
        if (s != null) {
            if (poison) amount *= (float) (1.0 - s.poisonResist());
            if (frost) amount *= (float) (1.0 - s.frostResist());
        }
        if (!bypassesArmor && amount > 0) {
            double armor = p.getArmorValue();
            if (armor > 20.0) {
                double tough = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS);
                double vanilla = OdStats.armorReduction(amount, armor, tough, true);
                double ours = OdStats.armorReduction(amount, armor, tough, false);
                if (vanilla < 0.999) amount *= (float) ((1.0 - ours) / (1.0 - vanilla));
            }
        }
        return amount;
    }

    /** Head: chance to resist a harmful effect. */
    public static boolean resistsAilment(Player p) {
        OdStats s = activeStats(p);
        return s != null && s.ailmentResist() > 0 && p.getRandom().nextDouble() < s.ailmentResist();
    }
}
