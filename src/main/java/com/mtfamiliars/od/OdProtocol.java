package com.mtfamiliars.od;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import java.util.Collection;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Od messages. Each version carries them inside one "od" packet per direction as plain bytes, so the message
 * format and handling are shared between Forge 1.20.1 and NeoForge 1.21.1.
 */
public final class OdProtocol {
    private OdProtocol() {}

    // server -> client
    public static final int S_SELF = 0;        // flow, mode, alloc[4], maxMahou, colour, fistCraters, fallCraters
    public static final int S_VISUAL = 1;      // entityId, flow, mode, alloc[4], colour, leak radius
    public static final int S_LEAK_SCAN = 2;   // radius, count, {id, x, y, z, height, colour}
    public static final int S_FAMILIAR_GLOW = 3; // count, {uuid}
    public static final int S_SPAWN_CIRCLE = 4; // pos, rate, halfWidth, height: open a Spawn circle's controls
    public static final int S_PENDING = 5;     // count, {entity uuid, name, type}: creatures familiarised, not yet defeated
    public static final int S_TANGIBLE = 6;    // pos, radius, min, max: open a Tangible Boundary's size controls

    // client -> server
    public static final int C_TOGGLE_FLOW = 0;
    public static final int C_SET_ALLOC = 1;   // alloc[4]
    public static final int C_SET_MODE = 2;    // mode
    public static final int C_TALISMAN_LOAD = 3; // hand
    public static final int C_TALISMAN_RENAME = 4; // hand, name
    public static final int C_SET_COLOUR = 5;  // rgb
    public static final int C_FIST_CRATERS = 7; // on
    public static final int C_SPAWN_RATE = 6;  // pos, rate, halfWidth, height: set a Spawn circle's rate and area
    public static final int C_CANCEL_PENDING = 8; // entity uuid: cancel a familiarise binding
    public static final int C_TANGIBLE_SIZE = 9;  // pos, radius: resize a Tangible Boundary
    public static final int C_FALL_CRATERS = 10;  // on: landing craters from long falls

    public static final int MAX_SCAN = 256;
    public static final int MAX_NAME = 50;

    public static byte[] build(int kind, Consumer<FriendlyByteBuf> body) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeByte(kind);
        body.accept(buf);
        byte[] out = new byte[buf.readableBytes()];
        buf.readBytes(out);
        buf.release();
        return out;
    }

    public static FriendlyByteBuf read(byte[] data) {
        return new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
    }

    public static void writeAlloc(FriendlyByteBuf buf, OdAllocation a) {
        for (int v : a.toArray()) buf.writeByte(v);
    }

    public static OdAllocation readAlloc(FriendlyByteBuf buf) {
        int[] v = new int[OdAllocation.PARTS];
        for (int i = 0; i < v.length; i++) v[i] = buf.readUnsignedByte();
        return OdAllocation.raw(v);
    }

    public static byte[] self(OdData d, int maxMahou) {
        return build(S_SELF, b -> {
            b.writeBoolean(d.flow);
            b.writeByte(d.mode.ordinal());
            writeAlloc(b, d.alloc);
            b.writeVarInt(Math.max(0, maxMahou));
            b.writeInt(d.alpha << 24 | d.colour); // aura opacity in the top byte
            b.writeBoolean(d.fistCraters);
            b.writeBoolean(d.fallCraters);
            b.writeBoolean(OdFlowSwitch.enabled()); // /odflowenabled: shows or hides the Od Flow menu
        });
    }

    public static byte[] visual(int entityId, OdData d) {
        return build(S_VISUAL, b -> {
            b.writeVarInt(entityId);
            b.writeBoolean(d.flow);
            b.writeByte(d.mode.ordinal());
            writeAlloc(b, d.alloc);
            b.writeInt(d.alpha << 24 | d.colour); // aura opacity in the top byte
            b.writeFloat((float) OdStats.leakRadius(Math.max(0, d.lastMaxMahou)));
            b.writeFloat((float) Math.min(1.0, Math.max(0, d.lastMaxMahou) / (double) OdStats.CAP_MAHOU));
        });
    }

    public static byte[] familiarGlow(Collection<UUID> ids) {
        return build(S_FAMILIAR_GLOW, b -> {
            b.writeVarInt(ids.size());
            for (UUID id : ids) b.writeUUID(id);
        });
    }
}
