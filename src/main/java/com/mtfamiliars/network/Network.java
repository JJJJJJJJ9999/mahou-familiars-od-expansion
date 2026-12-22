package com.mtfamiliars.network;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.familiar.FamiliarAction;
import com.mtfamiliars.familiar.FamiliarEntry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Networking facade; the rest of the mod only calls these static methods. */
public final class Network {
    private static final String VERSION = "2";
    private static SimpleChannel channel;

    private Network() {}

    public static void register() {
        channel = NetworkRegistry.newSimpleChannel(MahouFamiliars.id("main"), () -> VERSION, VERSION::equals, VERSION::equals);
        int id = 0;
        channel.messageBuilder(Packets.Sync.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Packets.Sync::encode).decoder(Packets.Sync::decode).consumerMainThread(Packets.Sync::handle).add();
        channel.messageBuilder(Packets.Possess.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Packets.Possess::encode).decoder(Packets.Possess::decode).consumerMainThread(Packets.Possess::handle).add();
        channel.messageBuilder(Packets.GhostMark.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Packets.GhostMark::encode).decoder(Packets.GhostMark::decode).consumerMainThread(Packets.GhostMark::handle).add();
        channel.messageBuilder(Packets.Action.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Packets.Action::encode).decoder(Packets.Action::decode).consumerMainThread(Packets.Action::handle).add();
        channel.messageBuilder(Packets.Signal.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Packets.Signal::encode).decoder(Packets.Signal::decode).consumerMainThread(Packets.Signal::handle).add();
        channel.messageBuilder(Packets.Input.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Packets.Input::encode).decoder(Packets.Input::decode).consumerMainThread(Packets.Input::handle).add();
        channel.messageBuilder(Packets.PossessAttack.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Packets.PossessAttack::encode).decoder(Packets.PossessAttack::decode).consumerMainThread(Packets.PossessAttack::handle).add();
        channel.messageBuilder(Packets.RequestSync.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Packets.RequestSync::encode).decoder(Packets.RequestSync::decode).consumerMainThread(Packets.RequestSync::handle).add();
        channel.messageBuilder(Packets.OdToClient.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Packets.OdToClient::encode).decoder(Packets.OdToClient::decode).consumerMainThread(Packets.OdToClient::handle).add();
        channel.messageBuilder(Packets.OdToServer.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Packets.OdToServer::encode).decoder(Packets.OdToServer::decode).consumerMainThread(Packets.OdToServer::handle).add();
    }

    // server -> client
    public static void sendSync(ServerPlayer p, int capacity, int pending, int reviveCost, int mahou, List<FamiliarEntry> entries) {
        channel.send(PacketDistributor.PLAYER.with(() -> p), new Packets.Sync(capacity, pending, reviveCost, mahou, entries));
    }

    public static void sendGhost(ServerPlayer p, int entityId) {
        channel.send(PacketDistributor.PLAYER.with(() -> p), new Packets.GhostMark(entityId));
    }

    public static void sendPossess(ServerPlayer p, int entityId) {
        channel.send(PacketDistributor.PLAYER.with(() -> p), new Packets.Possess(entityId));
    }

    public static void sendOd(ServerPlayer p, byte[] data) {
        channel.send(PacketDistributor.PLAYER.with(() -> p), new Packets.OdToClient(data));
    }

    public static void sendOdTrackingAndSelf(net.minecraft.world.entity.Entity e, byte[] data) {
        channel.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), new Packets.OdToClient(data));
    }

    // client -> server
    public static void sendOdToServer(byte[] data) {
        channel.sendToServer(new Packets.OdToServer(data));
    }

    public static void sendAction(FamiliarAction action, @Nullable UUID record) {
        channel.sendToServer(new Packets.Action(action, record));
    }

    public static void sendSignal(int entityId) {
        channel.sendToServer(new Packets.Signal(entityId));
    }

    public static void sendInput(float forward, float strafe, boolean jump, boolean sneak, float yaw, float pitch) {
        channel.sendToServer(new Packets.Input(forward, strafe, jump, sneak, yaw, pitch));
    }

    public static void sendPossessAttack(int entityId) {
        channel.sendToServer(new Packets.PossessAttack(entityId));
    }

    public static void requestSync() {
        channel.sendToServer(new Packets.RequestSync());
    }
}
