package com.mtfamiliars.network;

import com.mtfamiliars.client.ClientPacketHandler;
import com.mtfamiliars.familiar.FamiliarAction;
import com.mtfamiliars.familiar.FamiliarEntry;
import com.mtfamiliars.familiar.FamiliarManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public final class Packets {
    private Packets() {}

    // ---------------------------------------------------------------- S2C

    public record Sync(int capacity, int pending, int reviveCost, int mahou, List<FamiliarEntry> entries) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(capacity);
            buf.writeVarInt(pending);
            buf.writeVarInt(reviveCost);
            buf.writeInt(mahou);
            buf.writeVarInt(entries.size());
            for (FamiliarEntry e : entries) e.write(buf);
        }

        public static Sync decode(FriendlyByteBuf buf) {
            int cap = buf.readVarInt();
            int pending = buf.readVarInt();
            int reviveCost = buf.readVarInt();
            int mahou = buf.readInt();
            int n = Math.min(buf.readVarInt(), 64);
            List<FamiliarEntry> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(FamiliarEntry.read(buf));
            return new Sync(cap, pending, reviveCost, mahou, list);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            if (FMLEnvironment.dist.isClient()) ClientPacketHandler.sync(capacity, pending, reviveCost, mahou, entries);
        }
    }

    public record GhostMark(int entityId) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
        }

        public static GhostMark decode(FriendlyByteBuf buf) {
            return new GhostMark(buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            if (FMLEnvironment.dist.isClient()) ClientPacketHandler.ghost(entityId);
        }
    }

    public record Possess(int entityId) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId + 1);
        }

        public static Possess decode(FriendlyByteBuf buf) {
            return new Possess(buf.readVarInt() - 1);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            if (FMLEnvironment.dist.isClient()) ClientPacketHandler.possess(entityId);
        }
    }

    /** All Od flow messages to the client (see OdProtocol). */
    public record OdToClient(byte[] data) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeByteArray(data);
        }

        public static OdToClient decode(FriendlyByteBuf buf) {
            return new OdToClient(buf.readByteArray(1 << 16));
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            if (FMLEnvironment.dist.isClient()) com.mtfamiliars.client.od.OdClient.handle(data);
        }
    }

    // ---------------------------------------------------------------- C2S

    public record Action(FamiliarAction action, @Nullable UUID record) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(action.ordinal());
            buf.writeBoolean(record != null);
            if (record != null) buf.writeUUID(record);
        }

        public static Action decode(FriendlyByteBuf buf) {
            FamiliarAction a = FamiliarAction.byId(buf.readVarInt());
            UUID id = buf.readBoolean() ? buf.readUUID() : null;
            return new Action(a, id);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p != null) FamiliarManager.handleAction(p, action, record);
        }
    }

    public record Signal(int entityId) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
        }

        public static Signal decode(FriendlyByteBuf buf) {
            return new Signal(buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p != null) FamiliarManager.signal(p, entityId);
        }
    }

    public record Input(float forward, float strafe, boolean jump, boolean sneak, float yaw, float pitch) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeFloat(forward);
            buf.writeFloat(strafe);
            buf.writeBoolean(jump);
            buf.writeBoolean(sneak);
            buf.writeFloat(yaw);
            buf.writeFloat(pitch);
        }

        public static Input decode(FriendlyByteBuf buf) {
            return new Input(buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readFloat(), buf.readFloat());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p != null) FamiliarManager.updateInput(p, forward, strafe, jump, sneak, yaw, pitch);
        }
    }

    public record PossessAttack(int entityId) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entityId);
        }

        public static PossessAttack decode(FriendlyByteBuf buf) {
            return new PossessAttack(buf.readVarInt());
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p != null) FamiliarManager.possessAttack(p, entityId);
        }
    }

    public record RequestSync() {
        public void encode(FriendlyByteBuf buf) {
        }

        public static RequestSync decode(FriendlyByteBuf buf) {
            return new RequestSync();
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer p = ctx.get().getSender();
            if (p != null) FamiliarManager.sync(p);
        }
    }

    /** All Od flow messages to the server (see OdProtocol). */
    public record OdToServer(byte[] data) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeByteArray(data);
        }

        public static OdToServer decode(FriendlyByteBuf buf) {
            return new OdToServer(buf.readByteArray(4096));
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer sp = ctx.get().getSender();
            if (sp != null) com.mtfamiliars.od.OdManager.handle(sp, data);
        }
    }
}
