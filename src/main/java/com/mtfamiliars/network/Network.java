package com.mtfamiliars.network;

import com.mtfamiliars.client.ClientPacketHandler;
import com.mtfamiliars.familiar.FamiliarAction;
import com.mtfamiliars.familiar.FamiliarEntry;
import com.mtfamiliars.familiar.FamiliarManager;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Networking facade; the rest of the mod only calls these static methods. */
public final class Network {
    private Network() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("2");

        r.playToClient(Payloads.Sync.TYPE, Payloads.Sync.CODEC, (p, ctx) ->
                ctx.enqueueWork(() -> ClientPacketHandler.sync(p.capacity(), p.pending(), p.reviveCost(), p.mahou(), p.entries())));
        r.playToClient(Payloads.GhostMark.TYPE, Payloads.GhostMark.CODEC, (p, ctx) ->
                ctx.enqueueWork(() -> ClientPacketHandler.ghost(p.entityId())));
        r.playToClient(Payloads.Possess.TYPE, Payloads.Possess.CODEC, (p, ctx) ->
                ctx.enqueueWork(() -> ClientPacketHandler.possess(p.entityId())));

        r.playToClient(Payloads.OdToClient.TYPE, Payloads.OdToClient.CODEC, (p, ctx) ->
                ctx.enqueueWork(() -> com.mtfamiliars.client.od.OdClient.handle(p.data())));
        r.playToServer(Payloads.OdToServer.TYPE, Payloads.OdToServer.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) com.mtfamiliars.od.OdManager.handle(sp, p.data());
        }));

        r.playToServer(Payloads.Action.TYPE, Payloads.Action.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) FamiliarManager.handleAction(sp, p.action(), p.record());
        }));
        r.playToServer(Payloads.Signal.TYPE, Payloads.Signal.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) FamiliarManager.signal(sp, p.entityId());
        }));
        r.playToServer(Payloads.Input.TYPE, Payloads.Input.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp)
                FamiliarManager.updateInput(sp, p.forward(), p.strafe(), p.jump(), p.sneak(), p.yaw(), p.pitch());
        }));
        r.playToServer(Payloads.PossessAttack.TYPE, Payloads.PossessAttack.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) FamiliarManager.possessAttack(sp, p.entityId());
        }));
        r.playToServer(Payloads.RequestSync.TYPE, Payloads.RequestSync.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) FamiliarManager.sync(sp);
        }));
    }

    // server -> client
    public static void sendSync(ServerPlayer p, int capacity, int pending, int reviveCost, int mahou, List<FamiliarEntry> entries) {
        PacketDistributor.sendToPlayer(p, new Payloads.Sync(capacity, pending, reviveCost, mahou, entries));
    }

    public static void sendGhost(ServerPlayer p, int entityId) {
        PacketDistributor.sendToPlayer(p, new Payloads.GhostMark(entityId));
    }

    public static void sendPossess(ServerPlayer p, int entityId) {
        PacketDistributor.sendToPlayer(p, new Payloads.Possess(entityId));
    }

    public static void sendOd(ServerPlayer p, byte[] data) {
        PacketDistributor.sendToPlayer(p, new Payloads.OdToClient(data));
    }

    public static void sendOdTrackingAndSelf(net.minecraft.world.entity.Entity e, byte[] data) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(e, new Payloads.OdToClient(data));
    }

    // client -> server
    public static void sendOdToServer(byte[] data) {
        PacketDistributor.sendToServer(new Payloads.OdToServer(data));
    }

    public static void sendAction(FamiliarAction action, @Nullable UUID record) {
        PacketDistributor.sendToServer(new Payloads.Action(action, record));
    }

    public static void sendSignal(int entityId) {
        PacketDistributor.sendToServer(new Payloads.Signal(entityId));
    }

    public static void sendInput(float forward, float strafe, boolean jump, boolean sneak, float yaw, float pitch) {
        PacketDistributor.sendToServer(new Payloads.Input(forward, strafe, jump, sneak, yaw, pitch));
    }

    public static void sendPossessAttack(int entityId) {
        PacketDistributor.sendToServer(new Payloads.PossessAttack(entityId));
    }

    public static void requestSync() {
        PacketDistributor.sendToServer(new Payloads.RequestSync());
    }
}
