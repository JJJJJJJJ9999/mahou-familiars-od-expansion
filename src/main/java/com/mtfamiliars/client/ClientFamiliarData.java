package com.mtfamiliars.client;

import com.mtfamiliars.familiar.FamiliarEntry;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Client copy of the player's familiar inventory, filled by the server's sync packet. */
public final class ClientFamiliarData {
    public static int capacity = 6;
    public static int pending = 0;
    /** Mahou cost of reviving one fallen familiar. */
    public static int reviveCost = 50;
    /** Player's current mahou, or -1 if unknown. Refreshed whenever the inventory syncs. */
    public static int mahou = -1;
    public static List<FamiliarEntry> entries = List.of();
    /** Creatures you've familiarised but not yet defeated (they hold the "..." slots), by name. */
    public static List<PendingBind> pendingList = List.of();

    public record PendingBind(UUID entity, String name, String type) {}
    /** Bumped on every sync so open screens can refresh. */
    public static int version = 0;

    private ClientFamiliarData() {}

    public static void update(int cap, int pend, int cost, int currentMahou, List<FamiliarEntry> list) {
        capacity = cap;
        pending = pend;
        reviveCost = cost;
        mahou = currentMahou;
        entries = List.copyOf(list);
        version++;
    }

    @Nullable
    public static FamiliarEntry find(UUID id) {
        for (FamiliarEntry e : entries) if (e.id().equals(id)) return e;
        return null;
    }

    public static long onFieldCount() {
        return entries.stream().filter(FamiliarEntry::onField).count();
    }

    public static long fallenCount() {
        return entries.stream().filter(FamiliarEntry::dead).count();
    }

    public static long restingCount() {
        return entries.stream().filter(e -> !e.onField()).count();
    }

    public static void reset() {
        capacity = 6;
        pending = 0;
        entries = List.of();
        pendingList = List.of();
        version++;
    }
}
