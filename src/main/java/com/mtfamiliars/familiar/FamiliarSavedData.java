package com.mtfamiliars.familiar;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * World-wide storage of every player's familiar inventory (kept in the overworld's data folder so it
 * works for offline players too: a bound mob can die while its binder is logged out).
 */
public class FamiliarSavedData extends SavedData {
    private static final String NAME = "mahou_familiars";

    private final Map<UUID, List<FamiliarRecord>> records = new HashMap<>();
    /** Bound-but-still-alive entities: entity uuid -> binder uuid. They reserve a slot. */
    private final Map<UUID, UUID> pending = new HashMap<>();

    public static FamiliarSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(FamiliarSavedData::new, FamiliarSavedData::load, null), NAME);
    }

    public List<FamiliarRecord> records(UUID player) {
        return records.computeIfAbsent(player, k -> new ArrayList<>());
    }

    @Nullable
    public FamiliarRecord find(UUID player, UUID recordId) {
        List<FamiliarRecord> list = records.get(player);
        if (list == null) return null;
        for (FamiliarRecord r : list) if (r.id.equals(recordId)) return r;
        return null;
    }

    public void addPending(UUID entity, UUID player) {
        pending.put(entity, player);
        setDirty();
    }

    @Nullable
    public UUID removePending(UUID entity) {
        UUID removed = pending.remove(entity);
        if (removed != null) setDirty();
        return removed;
    }

    public int pendingCount(UUID player) {
        int n = 0;
        for (UUID p : pending.values()) if (p.equals(player)) n++;
        return n;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag players = new ListTag();
        records.forEach((player, list) -> {
            if (list.isEmpty()) return;
            CompoundTag p = new CompoundTag();
            p.putUUID("Player", player);
            ListTag l = new ListTag();
            for (FamiliarRecord r : list) l.add(r.save());
            p.put("Familiars", l);
            players.add(p);
        });
        tag.put("Players", players);

        ListTag pend = new ListTag();
        pending.forEach((entity, player) -> {
            CompoundTag p = new CompoundTag();
            p.putUUID("Entity", entity);
            p.putUUID("Player", player);
            pend.add(p);
        });
        tag.put("Pending", pend);
        return tag;
    }

    public static FamiliarSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        FamiliarSavedData data = new FamiliarSavedData();
        ListTag players = tag.getList("Players", Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag p = players.getCompound(i);
            List<FamiliarRecord> list = data.records(p.getUUID("Player"));
            ListTag l = p.getList("Familiars", Tag.TAG_COMPOUND);
            for (int j = 0; j < l.size(); j++) list.add(FamiliarRecord.load(l.getCompound(j)));
        }
        ListTag pend = tag.getList("Pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < pend.size(); i++) {
            CompoundTag p = pend.getCompound(i);
            data.pending.put(p.getUUID("Entity"), p.getUUID("Player"));
        }
        return data;
    }
}
