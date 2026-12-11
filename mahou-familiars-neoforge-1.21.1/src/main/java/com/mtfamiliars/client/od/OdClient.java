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
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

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
    public static int colour = 0x8C40FF;
    /** Bumped on every update from the server so open screens can refresh. */
    public static int version;

    /** What other clients need to draw a player's Od: aura parts, colour, and Od Leak reach / start time. */
    public record Visual(boolean flow, LeakMode mode, OdAllocation alloc, int colour, float leakRadius, float power, long leakStart) {
        public boolean leaking() {
            return flow && mode == LeakMode.LEAK;
        }
    }

    public record Marker(int id, double x, double y, double z, float height, int colour) {}

    private static final Map<Integer, Visual> VISUALS = new HashMap<>();
    private static List<Marker> markers = List.of();
    public static float leakRadius;

    @Nullable
    private static OdStats stats;

    // jump momentum
    private static double groundSpeed;
    private static double airSpeed = -1;
    private static double groundSpeedCap = 0.3;
    private static int talismanCooldown;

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
        stats = active() ? new OdStats(maxMahou, alloc) : null;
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
                    colour = buf.readInt() & 0xFFFFFF;
                    refreshStats();
                }
                case OdProtocol.S_VISUAL -> {
                    int id = buf.readVarInt();
                    boolean f = buf.readBoolean();
                    LeakMode m = LeakMode.byId(buf.readUnsignedByte());
                    OdAllocation a = OdProtocol.readAlloc(buf);
                    int c = buf.readInt() & 0xFFFFFF;
                    float radius = buf.readFloat();
                    float power = buf.readFloat();
                    Visual old = VISUALS.get(id);
                    boolean leakNow = f && m == LeakMode.LEAK;
                    long now = Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0;
                    // The Od Leak film grows from the moment the leak starts.
                    long start = old != null && old.leaking() && leakNow ? old.leakStart() : now;
                    VISUALS.put(id, new Visual(f, m, a, c, radius, power, start));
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
        colour = 0x8C40FF;
        LeakOverlay.clear();
        ClientGlow.clear();
        refreshStats();
    }

    // ------------------------------------------------------------------ queries

    /** What to draw the Od armour aura with, or null if this player shows no aura. */
    @Nullable
    public static Visual auraFor(Player p) {
        Visual v = VISUALS.get(p.getId());
        return v != null && v.flow() && v.mode() != LeakMode.NONE ? v : null;
    }

    /** Every player's Od visuals, by entity id. */
    public static Map<Integer, Visual> visuals() {
        return VISUALS;
    }

    public static void sendColour(int rgb) {
        Network.sendOdToServer(OdProtocol.build(OdProtocol.C_SET_COLOUR, b -> b.writeInt(rgb & 0xFFFFFF)));
    }

    public static List<Marker> markers() {
        return markers;
    }

    /** Od flow buffs apply (on, and not "No Leakage"). */
    public static boolean active() {
        return flow && mode != LeakMode.NONE;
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
        LeakOverlay.tick(mc);
        if (p.tickCount % 100 == 0) VISUALS.keySet().removeIf(id -> mc.level.getEntity(id) == null);
    }

    /** Called from the jump event for the local player. */
    public static void onLocalJump() {
        if (active() && groundSpeed > 0.02) airSpeed = Math.min(groundSpeed, groundSpeedCap);
    }

    /**
     * While Od flow is on, a jump keeps the horizontal speed you had before jumping until you land, always heading
     * the way you're looking.
     */
    private static void jumpMomentum(LocalPlayer p) {
        boolean usable = active() && !p.getAbilities().flying && !p.isFallFlying() && !p.isInWater() && !p.isInLava()
                && !p.isPassenger() && !p.onClimbable() && !ClientPossession.active() && !p.isSpectator();
        if (!usable) {
            airSpeed = -1;
            return;
        }
        if (p.onGround()) {
            groundSpeed = Math.hypot(p.getX() - p.xo, p.getZ() - p.zo);
            // Never more than your normal sprinting speed, so landing and jumping again can't stack speed.
            groundSpeedCap = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) * 1.3 * 2.2;
            airSpeed = -1;
            return;
        }
        if (airSpeed <= 0) return;
        double yaw = Math.toRadians(p.getYRot());
        Vec3 v = p.getDeltaMovement();
        p.setDeltaMovement(-Math.sin(yaw) * airSpeed, v.y, Math.cos(yaw) * airSpeed);
    }
}
