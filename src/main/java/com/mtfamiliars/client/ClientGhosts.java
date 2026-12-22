package com.mtfamiliars.client;

import java.util.HashSet;
import java.util.Set;

/**
 * Entity ids the server told us are familiar ghosts. Kept free of client-only imports because
 * FamiliarEvents (common code) queries it on the logical client.
 */
public final class ClientGhosts {
    private static final Set<Integer> GHOSTS = new HashSet<>();

    private ClientGhosts() {}

    public static void mark(int entityId) {
        GHOSTS.add(entityId);
    }

    public static boolean isGhost(int entityId) {
        return GHOSTS.contains(entityId);
    }

    public static void clear() {
        GHOSTS.clear();
    }
}
