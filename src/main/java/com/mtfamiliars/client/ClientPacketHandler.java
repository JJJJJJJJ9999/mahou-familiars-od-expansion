package com.mtfamiliars.client;

import com.mtfamiliars.familiar.FamiliarEntry;

import java.util.List;

/** Client-side packet handling (only ever called on the physical client). */
public final class ClientPacketHandler {
    private ClientPacketHandler() {}

    public static void sync(int capacity, int pending, int reviveCost, int mahou, List<FamiliarEntry> entries) {
        ClientFamiliarData.update(capacity, pending, reviveCost, mahou, entries);
    }

    public static void ghost(int entityId) {
        ClientGhosts.mark(entityId);
    }

    public static void possess(int entityId) {
        if (entityId < 0) ClientPossession.stopLocal();
        else ClientPossession.start(entityId);
    }
}
