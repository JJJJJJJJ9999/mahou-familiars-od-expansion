package com.mtfamiliars.client.od;

import com.mtfamiliars.client.ClientPossession;
import com.mtfamiliars.item.OdTalismanItem;
import com.mtfamiliars.od.ClientGlow;
import com.mtfamiliars.od.LeakMode;
import com.mtfamiliars.od.OdAllocation;
import com.mtfamiliars.od.OdManager;
import com.mtfamiliars.od.OdProtocol;
import com.mtfamiliars.od.OdStats;
import com.mtfamiliars.network.Network;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Client state of Od flow: own settings, other players' auras, Mana Leak results, jump momentum. */
public final class OdClient {
    public static boolean flow;
    public static LeakMode mode = LeakMode.CONTAINED;
    public static OdAllocation alloc = OdAllocation.BALANCED;
    public static int maxMahou;
    /** Bumped on every update from the server so open screens can refresh. */
    public static int version;

    public record Visual(boolean flow, LeakMode mode, OdAllocation alloc) {}

    public record Marker(int id, double x, double y, double z, float height, int colour) {}

    private static final Map<Integer, Visual> VISUALS = new HashMap<>();
    private static List<Marker> markers = List.of();
    public static float leakRadius;

    @Nullable
    private static OdStats stats;

    // jump momentum
    private static double groundSpeed;
    private static double airSpeed = -1;
    private static int talismanCooldown;

    private static final DustParticleOptions LEAK_DUST = new DustParticleOptions(new Vector3f(0.65f, 0.3f, 1.0f), 1.2f);

    private OdClient() {}

    public static void init() {
        OdManager.clientStats = p -> p == Minecraft.getInstance().player ? stats : null;
        OdTalismanItem.openRename = hand -> Minecraft.getInstance().setScreen(new TalismanRenameScreen(hand));
    }

    @Nullable
    public static OdStats stats() {
        return stats;
    }

    private static void refreshStats() {
        stats = flow ? new OdStats(maxMahou, alloc) : null;
        version++;
    }

    // ------------------------------------------------------------------ messages from the server

    public static void handle(byte[] data) {
        FriendlyByteBuf buf = OdProtocol.read(data);
        try {
            int kind = buf.readUnsignedByte();
            switch (kind) {
                case OdProtocol.S_SELF -> {
                    flow = buf.readBoolean();
                    mode = LeakMode.byId(buf.readUnsignedByte());
                    alloc = OdProtocol.readAlloc(buf);
                    maxMahou = buf.readVarInt();
                    refreshStats();
                }
                case OdProtocol.S_VISUAL -> {
                    int id = buf.readVarInt();
                    boolean f = buf.readBoolean();
                    LeakMode m = LeakMode.byId(buf.readUnsignedByte());
                    OdAllocation a = OdProtocol.readAlloc(buf);
                    VISUALS.put(id, new Visual(f, m, a));
                }
                case OdProtocol.S_LEAK_SCAN -> {
                    leakRadius = buf.readFloat();
                    int n = Math.min(buf.readVarInt(), OdProtocol.MAX_SCAN);
                    List<Marker> list = new ArrayList<>(n);
                    Map<Integer, Integer> glow = new HashMap<>(n * 2);
                    for (int i = 0; i < n; i++) {
                        Marker m = new Marker(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readInt());
                        list.add(m);
                        glow.put(m.id(), m.colour());
                    }
                    markers = list;
                    ClientGlow.setLeak(glow);
                }
                case OdProtocol.S_FAMILIAR_GLOW -> {
                    int n = Math.min(buf.readVarInt(), 256);
                    Set<UUID> ids = new HashSet<>(n * 2);
                    for (int i = 0; i < n; i++) ids.add(buf.readUUID());
                    ClientGlow.setFamiliars(ids);
                }
                default -> {}
            }
        } catch (RuntimeException ignored) {
        } finally {
            buf.release();
        }
    }

    public static void reset() {
        flow = false;
        mode = LeakMode.CONTAINED;
        alloc = OdAllocation.BALANCED;
        maxMahou = 0;
        VISUALS.clear();
        markers = List.of();
        leakRadius = 0;
        airSpeed = -1;
        ClientGlow.clear();
        refreshStats();
    }

    // ------------------------------------------------------------------ queries

    /** Allocation to draw the mana armour aura with, or null if this player shows no aura. */
    @Nullable
    public static OdAllocation auraFor(Player p) {
        Visual v = VISUALS.get(p.getId());
        return v != null && v.flow() && v.mode() != LeakMode.NONE ? v.alloc() : null;
    }

    public static List<Marker> markers() {
        return markers;
    }

    public static boolean leaking() {
        return flow && mode == LeakMode.LEAK;
    }

    // ------------------------------------------------------------------ requests to the server

    public static void toggleFlow() {
        Network.sendOdToServer(OdProtocol.build(OdProtocol.C_TOGGLE_FLOW, b -> {}));
    }

    public static void sendAllocation(OdAllocation a) {
        Network.sendOdToServer(OdProtocol.build(OdProtocol.C_SET_ALLOC, b -> OdProtocol.writeAlloc(b, a)));
    }

    public static void sendMode(LeakMode m) {
        Network.sendOdToServer(OdProtocol.build(OdProtocol.C_SET_MODE, b -> b.writeByte(m.ordinal())));
    }

    public static void sendRename(InteractionHand hand, String name) {
        Network.sendOdToServer(OdProtocol.build(OdProtocol.C_TALISMAN_RENAME, b -> {
            b.writeBoolean(hand == InteractionHand.OFF_HAND);
            b.writeUtf(name, OdProtocol.MAX_NAME * 4);
        }));
    }

    /** Called on left-click with a talisman in the main hand. Returns true if the click was used. */
    public static boolean talismanLeftClick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.getMainHandItem().getItem() instanceof OdTalismanItem)) return false;
        if (talismanCooldown <= 0) {
            talismanCooldown = 10;
            Network.sendOdToServer(OdProtocol.build(OdProtocol.C_TALISMAN_LOAD, b -> b.writeBoolean(false)));
        }
        return true;
    }

    // ------------------------------------------------------------------ per tick

    public static void tick(Minecraft mc) {
        if (talismanCooldown > 0) talismanCooldown--;
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        jumpMomentum(p);
        leakParticles(mc);
        if (p.tickCount % 100 == 0) VISUALS.keySet().removeIf(id -> mc.level.getEntity(id) == null);
    }

    /** Called from the jump event for the local player. */
    public static void onLocalJump() {
        if (flow && groundSpeed > 0.02) airSpeed = groundSpeed;
    }

    /**
     * While Od flow is on, a jump keeps the horizontal speed you had before jumping until you land, always heading
     * the way you're looking.
     */
    private static void jumpMomentum(LocalPlayer p) {
        boolean usable = flow && !p.getAbilities().flying && !p.isFallFlying() && !p.isInWater() && !p.isInLava()
                && !p.isPassenger() && !p.onClimbable() && !ClientPossession.active() && !p.isSpectator();
        if (!usable) {
            airSpeed = -1;
            return;
        }
        if (p.onGround()) {
            groundSpeed = Math.hypot(p.getX() - p.xo, p.getZ() - p.zo);
            airSpeed = -1;
            return;
        }
        if (airSpeed <= 0) return;
        double yaw = Math.toRadians(p.getYRot());
        Vec3 v = p.getDeltaMovement();
        p.setDeltaMovement(-Math.sin(yaw) * airSpeed, v.y, Math.cos(yaw) * airSpeed);
    }

    /** Expanding rings of Od around players using Mana Leak (only near the camera, few particles). */
    private static void leakParticles(Minecraft mc) {
        if (mc.options.particles().get().getId() == 2 || mc.level.getGameTime() % 2 != 0) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (Map.Entry<Integer, Visual> e : VISUALS.entrySet()) {
            Visual v = e.getValue();
            if (!v.flow() || v.mode() != LeakMode.LEAK) continue;
            Entity ent = mc.level.getEntity(e.getKey());
            if (ent == null || ent.distanceToSqr(cam) > 64 * 64) continue;
            float phase = (mc.level.getGameTime() % 40) / 40.0f;
            double r = 1.0 + phase * 15.0;
            int count = 16;
            double y = ent.getY() + 0.1;
            double off = (mc.level.getGameTime() * 0.05) % (Math.PI * 2);
            for (int i = 0; i < count; i++) {
                double a = off + i * (Math.PI * 2 / count);
                mc.level.addParticle(LEAK_DUST, ent.getX() + Math.cos(a) * r, y, ent.getZ() + Math.sin(a) * r, 0, 0.02, 0);
            }
        }
    }
}
