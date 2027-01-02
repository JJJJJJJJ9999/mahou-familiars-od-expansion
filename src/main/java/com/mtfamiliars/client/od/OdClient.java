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

/** Client state of Od flow: own settings, other players' auras, Od Leak results. */
public final class OdClient {
    public static boolean flow;
    public static LeakMode mode = LeakMode.CONTAINED;
    /** Bare-fist block breaking makes craters (server setting, mirrored for the Od Flow menu). */
    public static boolean fistCraters = true;
    public static boolean fallCraters = true;
    /** Od flow is allowed on this server (/odflowenabled). Off hides the Od Flow menu. */
    public static boolean serverEnabled = true;
    public static OdAllocation alloc = OdAllocation.BALANCED;
    public static int maxMahou;
    public static int colour = 0x8C40FF;
    /** Your aura opacity, 26..255. */
    public static int alpha = 255;
    /** Bumped on every update from the server so open screens can refresh. */
    public static int version;

    /** What other clients need to draw a player's Od: aura parts, colour, and Od Leak reach / start time. */
    public record Visual(boolean flow, LeakMode mode, OdAllocation alloc, int colour, float leakRadius, float power, long leakStart,
                         float opacity) {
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

    private static int talismanCooldown;

    private OdClient() {}

    public static void init() {
        OdManager.clientStats = p -> p == Minecraft.getInstance().player ? stats : null;
        OdClientSettings.load();
        OdTalismanItem.openRename = hand -> Minecraft.getInstance().setScreen(new TalismanRenameScreen(hand));
    }

    @Nullable
    public static OdStats stats() {
        return stats;
    }

    private static void refreshStats() {
        stats = active() ? new OdStats(maxMahou, alloc, mode == LeakMode.LEAK) : null;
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
                    int argb = buf.readInt();
                    colour = argb & 0xFFFFFF;
                    alpha = argb >>> 24 == 0 ? 255 : argb >>> 24;
                    fistCraters = buf.readBoolean();
                    if (buf.readableBytes() > 0) fallCraters = buf.readBoolean();
                    if (buf.readableBytes() > 0) serverEnabled = buf.readBoolean();
                    com.mtfamiliars.od.WaterWalk.clientCan = flow && mode == LeakMode.LEAK && maxMahou >= com.mtfamiliars.od.WaterWalk.MAHOU;
                    refreshStats();
                }
                case OdProtocol.S_VISUAL -> {
                    int id = buf.readVarInt();
                    boolean f = buf.readBoolean();
                    LeakMode m = LeakMode.byId(buf.readUnsignedByte());
                    OdAllocation a = OdProtocol.readAlloc(buf);
                    int argb = buf.readInt();
                    int c = argb & 0xFFFFFF;
                    float opacity = argb >>> 24 == 0 ? 1f : (argb >>> 24) / 255f;
                    float radius = buf.readFloat();
                    float power = buf.readFloat();
                    Visual old = VISUALS.get(id);
                    boolean leakNow = f && m == LeakMode.LEAK;
                    long now = Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0;
                    // The Od Leak film grows from the moment the leak starts.
                    long start = old != null && old.leaking() && leakNow ? old.leakStart() : now;
                    VISUALS.put(id, new Visual(f, m, a, c, radius, power, start, opacity));
                }
                case OdProtocol.S_LEAK_SCAN -> {
                    leakRadius = buf.readFloat();
                    int n = Math.min(buf.readVarInt(), OdProtocol.MAX_SCAN);
                    List<Marker> list = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        Marker m = new Marker(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readInt());
                        list.add(m);
                    }
                    markers = list;
                    refreshGlow();
                }
                case OdProtocol.S_SPAWN_CIRCLE -> {
                    net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.of(buf.readLong());
                    float rate = buf.readFloat();
                    int hw = buf.readableBytes() > 0 ? buf.readVarInt() : 20;
                    int h = buf.readableBytes() > 0 ? buf.readVarInt() : 3;
                    Minecraft.getInstance().setScreen(new com.mtfamiliars.client.screen.SpawnCircleScreen(pos, rate, hw, h));
                }
                case OdProtocol.S_PENDING -> {
                    int n = Math.min(buf.readVarInt(), 512);
                    List<com.mtfamiliars.client.ClientFamiliarData.PendingBind> list = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        list.add(new com.mtfamiliars.client.ClientFamiliarData.PendingBind(buf.readUUID(), buf.readUtf(128), buf.readUtf(256)));
                    }
                    com.mtfamiliars.client.ClientFamiliarData.pendingList = List.copyOf(list);
                    com.mtfamiliars.client.ClientFamiliarData.version++;
                }
                case OdProtocol.S_TANGIBLE -> {
                    net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.of(buf.readLong());
                    int r = buf.readVarInt(), min = buf.readVarInt(), max = buf.readVarInt();
                    Minecraft.getInstance().setScreen(new com.mtfamiliars.client.screen.TangibleSizeScreen(pos, r, min, max));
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

    /** Od Leak detections are drawn as screen boxes (LeakMarkers), not glowing outlines. */
    private static void refreshGlow() {
        ClientGlow.setLeak(java.util.Map.of());
    }

    public static void reset() {
        com.mtfamiliars.od.WaterWalk.clientCan = false;
        flow = false;
        mode = LeakMode.CONTAINED;
        alloc = OdAllocation.BALANCED;
        maxMahou = 0;
        VISUALS.clear();
        markers = List.of();
        leakRadius = 0;
        LeakDetector.clear();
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

    public static void sendColour(int rgb, int opacity) {
        int a = Math.max(26, Math.min(255, opacity));
        Network.sendOdToServer(OdProtocol.build(OdProtocol.C_SET_COLOUR, b -> b.writeInt(a << 24 | (rgb & 0xFFFFFF))));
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
        LeakOverlay.tick(mc);
        if (!leaking() && !markers.isEmpty()) markers = List.of(); // server-reported hidden creatures
        LeakDetector.tick(mc);
        OdPerf.tick(mc, LeakOverlay.active() || LeakDetector.count() > 0);
        if (p.tickCount % 100 == 0) VISUALS.keySet().removeIf(id -> mc.level.getEntity(id) == null);
    }
}
