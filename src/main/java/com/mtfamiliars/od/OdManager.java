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
        OdData d = DATA.computeIfAbsent(p.getUUID(), k -> OdData.load(p));
        if (d.flow && !OdFlowSwitch.enabled()) { // Od flow is off for the whole server (/odflowenabled false)
            d.flow = false;
            d.leakTicks = 0;
            d.save(p);
        }
        return d;
    }

    /** The Od bonuses this player has right now, or null if Od flow is off. Works on both sides. */
    @Nullable
    public static OdStats activeStats(Player p) {
        if (p.level().isClientSide) return clientStats.apply(p);
        if (!(p instanceof ServerPlayer sp)) return null;
        OdData d = get(sp);
        if (!d.active()) return null;
        int max = d.lastMaxMahou >= 0 ? d.lastMaxMahou : MahouCompat.getMaxMahou(sp);
        return new OdStats(max, d.alloc, d.mode == LeakMode.LEAK);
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
        holdMahou(p, d);
        if (!d.active() || !p.isAlive()) return;
        OdStats stats = new OdStats(d.lastMaxMahou, d.alloc, d.mode == LeakMode.LEAK);
        refundHunger(p, d, stats.hungerReduction());
        // Od Leak detection runs on each player's own game now (LeakDetector), so the server no longer searches
        // the leak's area or sends results.
        // Fully fire-proof: don't even keep burning.
        if (p.isOnFire() && OdStats.fireResist(d.lastMaxMahou) >= 1.0) p.clearFire();
        if (d.mode == LeakMode.LEAK) {
            d.leakTicks++;
            if (d.leakTicks % 10 == 1) InvisibleSense.scan(p, d); // creatures hidden from the player's game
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
            OdStats s = new OdStats(max, d.alloc, d.mode == LeakMode.LEAK);
            d.mahouCarry += s.mahouRegen();
            int add = (int) d.mahouCarry;
            if (add > 0) {
                d.mahouCarry -= add;
                MahouCompat.addMahou(p, add, p.tickCount % 100 == 0);
            }
            double heal = s.healthRegen();
            if (heal > 0 && p.getHealth() < p.getMaxHealth() && p.getFoodData().getFoodLevel() >= 7) {
                p.heal((float) heal);
            }
        }

        // Passive regen scaled by max mahou: only while Od flow is off for the whole server (/odregenscale).
        if (OdRegenScale.applies() && p.isAlive() && max > 0) {
            d.scaleCarry += OdRegenScale.rate(max);
            int add = (int) d.scaleCarry;
            if (add > 0) {
                d.scaleCarry -= add;
                MahouCompat.addMahou(p, add, true);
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
            OdAttributes.apply(p, new OdStats(d.lastMaxMahou, d.alloc, d.mode == LeakMode.LEAK));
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
        if (!OdFlowSwitch.enabled()) on = false; // nothing can switch it on while it's disabled for the server
        OdData d = get(p);
        if (d.flow == on) return;
        d.flow = on;
        d.leakTicks = 0;
        d.lastExhaustion = -1;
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
        if (!OdFlowSwitch.enabled()) {
            p.displayClientMessage(Component.translatable("msg.mahou_familiars.od_flow_disabled").withStyle(ChatFormatting.RED), true);
            return;
        }
        OdData d = get(p);
        d.mode = mode;
        d.leakTicks = 0;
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
                case OdProtocol.C_TOGGLE_FLOW -> {
                    if (OdFlowSwitch.enabled()) {
                        setFlow(p, !get(p).flow);
                    } else {
                        p.displayClientMessage(Component.translatable("msg.mahou_familiars.od_flow_disabled").withStyle(ChatFormatting.RED), true);
                    }
                }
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
                    int argb = buf.readInt();
                    d.colour = argb & 0xFFFFFF;
                    int a = argb >>> 24;
                    d.alpha = a == 0 ? 255 : Math.max(OdData.MIN_ALPHA, a);
                    d.save(p);
                    sendSelf(p, d);
                    broadcastVisual(p, d);
                }
                case OdProtocol.C_FALL_CRATERS -> {
                    OdData d = get(p);
                    d.fallCraters = buf.readBoolean();
                    d.save(p);
                    sendSelf(p, d);
                }
                case OdProtocol.C_FIST_CRATERS -> {
                    OdData d = get(p);
                    d.fistCraters = buf.readBoolean();
                    d.save(p);
                    sendSelf(p, d);
                }
                case OdProtocol.C_SPAWN_RATE -> {
                    net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.of(buf.readLong());
                    float rate = buf.readFloat();
                    if (Float.isFinite(rate) && p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 64
                            && p.level().isLoaded(pos)
                            && p.level().getBlockEntity(pos) instanceof com.mtfamiliars.block.SpawnCircleBlockEntity circle
                            && circle.canControl(p)) {
                        circle.setRate(rate);
                        if (buf.readableBytes() > 0) circle.setSize(buf.readVarInt(), buf.readVarInt());
                        p.displayClientMessage(Component.translatable("msg.mahou_familiars.spawn_rate_set",
                                String.format("%.2f", circle.rate()), circle.halfWidth() * 2, circle.halfWidth() * 2,
                                circle.height()).withStyle(ChatFormatting.GREEN), true);
                    }
                }
                case OdProtocol.C_CANCEL_PENDING -> com.mtfamiliars.familiar.FamiliarManager.cancelPending(p, buf.readUUID());
                case OdProtocol.C_TANGIBLE_SIZE -> com.mtfamiliars.compat.TangibleSize.set(p,
                        net.minecraft.core.BlockPos.of(buf.readLong()), buf.readVarInt());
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
    /**
     * Od Leak pours your Od out: no mahou regeneration at all while you leak, from any source (Mahou Tsukai's own
     * regen, the Head, regen items and effects, other mods). Every tick the pool is put back down to the lowest it
     * has been since the leak started; spending still lowers it.
     */
    private static void holdMahou(ServerPlayer p, OdData d) {
        if (!(d.active() && d.mode == LeakMode.LEAK) || !p.isAlive()) {
            d.leakPool = -1;
            return;
        }
        int pool = MahouCompat.getPool(p);
        if (pool < 0) return;
        if (d.leakPool < 0 || pool < d.leakPool) {
            d.leakPool = pool;
        } else if (pool > d.leakPool) {
            MahouCompat.setPool(p, d.leakPool);
        }
    }

    /** Fire and lava protection right now (0 = none, 1 = immune): Od flow on, in Contained or Od Leak. */
    public static double fireResist(Player p) {
        if (!(p instanceof ServerPlayer sp)) return 0;
        OdData d = get(sp);
        return d.active() ? OdStats.fireResist(d.lastMaxMahou) : 0;
    }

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
