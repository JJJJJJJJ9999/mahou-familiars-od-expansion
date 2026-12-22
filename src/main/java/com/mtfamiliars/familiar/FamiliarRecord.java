package com.mtfamiliars.familiar;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** One parchment in a player's familiar inventory (server side, persisted). */
public class FamiliarRecord {
    public final UUID id;
    public String entityType;
    public String name;
    /** Snapshot of the entity taken when it died while familiarised. Used to create the summon. */
    public CompoundTag entityData;

    public boolean onField;
    /** UUID of the currently summoned entity (or its ghost), if on the field. */
    @Nullable public UUID activeEntity;
    /** Snapshot of the summoned entity taken when its chunk unloaded, used by "call back". */
    @Nullable public CompoundTag stash;

    public MovementMode movement = MovementMode.FOLLOW;
    public AttackMode attack = AttackMode.NEUTRAL;

    /** True after the summoned familiar died: summoning it shows its ghost until it is revived. */
    public boolean dead;
    /** Health kept between dismiss and re-summon. Negative = full health. */
    public float health = -1f;
    /** Max health last seen (for display). 0 = unknown. */
    public float maxHealth;
    /** Familiar level (1-15) and XP towards the next level. */
    public int level = 1;
    public int xp;

    public FamiliarRecord(UUID id) {
        this.id = id;
    }

    public static FamiliarRecord fromDeath(Entity entity) {
        FamiliarRecord r = new FamiliarRecord(UUID.randomUUID());
        r.entityType = EntityType.getKey(entity.getType()).toString();
        r.name = entity.getDisplayName().getString();
        if (entity instanceof LivingEntity le) r.maxHealth = le.getMaxHealth();
        CompoundTag tag = snapshot(entity);
        // Fresh summon: strip combat / death state.
        for (String key : new String[]{"Health", "DeathTime", "HurtTime", "HurtByTimestamp", "Fire", "ActiveEffects",
                "active_effects", "Brain", "AngryAt", "AngerTime", "FallDistance", "Air",
                "DragonPhase", "DragonDeathTime", "Invul", "NoAI", "NoGravity"}) {
            tag.remove(key);
        }
        r.entityData = tag;
        return r;
    }

    /** Full entity snapshot that can be fed back into EntityType.create(tag, level). */
    public static CompoundTag snapshot(Entity entity) {
        CompoundTag tag = new CompoundTag();
        entity.saveWithoutId(tag);
        tag.putString("id", EntityType.getKey(entity.getType()).toString());
        tag.remove("UUID");
        tag.remove("Pos");
        tag.remove("Motion");
        tag.remove("Passengers");
        tag.remove("Leash");
        tag.remove("leash");
        return tag;
    }

    public FamiliarEntry toEntry() {
        return new FamiliarEntry(id, entityType, name, onField, movement.ordinal(), attack.ordinal(), dead, health, maxHealth, level, xp);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.putString("Type", entityType);
        tag.putString("Name", name);
        tag.put("Data", entityData);
        tag.putBoolean("OnField", onField);
        if (activeEntity != null) tag.putUUID("Active", activeEntity);
        if (stash != null) tag.put("Stash", stash);
        tag.putInt("Movement", movement.ordinal());
        tag.putInt("Attack", attack.ordinal());
        tag.putBoolean("Dead", dead);
        tag.putFloat("Health", health);
        tag.putFloat("MaxHealth", maxHealth);
        tag.putInt("Level", level);
        tag.putInt("Xp", xp);
        return tag;
    }

    public static FamiliarRecord load(CompoundTag tag) {
        FamiliarRecord r = new FamiliarRecord(tag.getUUID("Id"));
        r.entityType = tag.getString("Type");
        r.name = tag.getString("Name");
        r.entityData = tag.getCompound("Data");
        r.onField = tag.getBoolean("OnField");
        r.activeEntity = tag.hasUUID("Active") ? tag.getUUID("Active") : null;
        r.stash = tag.contains("Stash") ? tag.getCompound("Stash") : null;
        r.movement = MovementMode.byId(tag.getInt("Movement"));
        r.attack = AttackMode.byId(tag.getInt("Attack"));
        r.dead = tag.getBoolean("Dead");
        r.health = tag.contains("Health") ? tag.getFloat("Health") : -1f;
        r.maxHealth = tag.getFloat("MaxHealth");
        r.level = Math.max(1, Math.min(FamiliarLevels.MAX_LEVEL, tag.contains("Level") ? tag.getInt("Level") : 1));
        r.xp = Math.max(0, tag.getInt("Xp"));
        return r;
    }
}
