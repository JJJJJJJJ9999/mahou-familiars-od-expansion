package com.mtfamiliars.familiar;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** Client-facing summary of one parchment in the familiar inventory. */
public record FamiliarEntry(UUID id, String entityType, String name, boolean onField, int movement, int attack,
                            boolean dead, float health, float maxHealth, int level, int xp) {

    public MovementMode movementMode() {
        return MovementMode.byId(movement);
    }

    public AttackMode attackMode() {
        return AttackMode.byId(attack);
    }

    /** On the field as a ghost (died, not yet revived). */
    public boolean ghostOnField() {
        return dead && onField;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(id);
        buf.writeUtf(entityType);
        buf.writeUtf(name);
        buf.writeBoolean(onField);
        buf.writeVarInt(movement);
        buf.writeVarInt(attack);
        buf.writeBoolean(dead);
        buf.writeFloat(health);
        buf.writeFloat(maxHealth);
        buf.writeVarInt(level);
        buf.writeVarInt(xp);
    }

    public static FamiliarEntry read(FriendlyByteBuf buf) {
        return new FamiliarEntry(buf.readUUID(), buf.readUtf(), buf.readUtf(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(),
                buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt());
    }
}
