package com.mtfamiliars.network;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.familiar.FamiliarAction;
import com.mtfamiliars.familiar.FamiliarEntry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Payloads {
    private Payloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String name) {
        return new CustomPacketPayload.Type<>(MahouFamiliars.id(name));
    }

    // ---------------------------------------------------------------- S2C

    public record Sync(int capacity, int pending, int reviveCost, int mahou, List<FamiliarEntry> entries) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = typeOf("sync");
        public static final StreamCodec<FriendlyByteBuf, Sync> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.capacity);
            buf.writeVarInt(p.pending);
            buf.writeVarInt(p.reviveCost);
            buf.writeInt(p.mahou);
            buf.writeVarInt(p.entries.size());
            for (FamiliarEntry e : p.entries) e.write(buf);
        }, buf -> {
            int cap = buf.readVarInt();
            int pending = buf.readVarInt();
            int reviveCost = buf.readVarInt();
            int mahou = buf.readInt();
            int n = Math.min(buf.readVarInt(), 64);
            List<FamiliarEntry> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(FamiliarEntry.read(buf));
            return new Sync(cap, pending, reviveCost, mahou, list);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record GhostMark(int entityId) implements CustomPacketPayload {
        public static final Type<GhostMark> TYPE = typeOf("ghost");
        public static final StreamCodec<FriendlyByteBuf, GhostMark> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeVarInt(p.entityId),
                buf -> new GhostMark(buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Possess(int entityId) implements CustomPacketPayload {
        public static final Type<Possess> TYPE = typeOf("possess");
        public static final StreamCodec<FriendlyByteBuf, Possess> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeVarInt(p.entityId + 1),
                buf -> new Possess(buf.readVarInt() - 1));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------------------------------------------------------------- C2S

    public record Action(FamiliarAction action, @Nullable UUID record) implements CustomPacketPayload {
        public static final Type<Action> TYPE = typeOf("action");
        public static final StreamCodec<FriendlyByteBuf, Action> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.action.ordinal());
            buf.writeBoolean(p.record != null);
            if (p.record != null) buf.writeUUID(p.record);
        }, buf -> {
            FamiliarAction a = FamiliarAction.byId(buf.readVarInt());
            UUID id = buf.readBoolean() ? buf.readUUID() : null;
            return new Action(a, id);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Signal(int entityId) implements CustomPacketPayload {
        public static final Type<Signal> TYPE = typeOf("signal");
        public static final StreamCodec<FriendlyByteBuf, Signal> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeVarInt(p.entityId),
                buf -> new Signal(buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Input(float forward, float strafe, boolean jump, boolean sneak, float yaw, float pitch) implements CustomPacketPayload {
        public static final Type<Input> TYPE = typeOf("input");
        public static final StreamCodec<FriendlyByteBuf, Input> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeFloat(p.forward);
            buf.writeFloat(p.strafe);
            buf.writeBoolean(p.jump);
            buf.writeBoolean(p.sneak);
            buf.writeFloat(p.yaw);
            buf.writeFloat(p.pitch);
        }, buf -> new Input(buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readFloat(), buf.readFloat()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PossessAttack(int entityId) implements CustomPacketPayload {
        public static final Type<PossessAttack> TYPE = typeOf("possess_attack");
        public static final StreamCodec<FriendlyByteBuf, PossessAttack> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeVarInt(p.entityId),
                buf -> new PossessAttack(buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RequestSync() implements CustomPacketPayload {
        public static final Type<RequestSync> TYPE = typeOf("request_sync");
        public static final StreamCodec<FriendlyByteBuf, RequestSync> CODEC = StreamCodec.unit(new RequestSync());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------------------------------------------------------------- Od flow (see OdProtocol)

    public record OdToClient(byte[] data) implements CustomPacketPayload {
        public static final Type<OdToClient> TYPE = typeOf("od_s2c");
        public static final StreamCodec<FriendlyByteBuf, OdToClient> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeByteArray(p.data),
                buf -> new OdToClient(buf.readByteArray(1 << 16)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record OdToServer(byte[] data) implements CustomPacketPayload {
        public static final Type<OdToServer> TYPE = typeOf("od_c2s");
        public static final StreamCodec<FriendlyByteBuf, OdToServer> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeByteArray(p.data),
                buf -> new OdToServer(buf.readByteArray(4096)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
