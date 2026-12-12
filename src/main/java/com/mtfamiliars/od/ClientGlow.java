package com.mtfamiliars.od;

import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Which entities the local player sees outlined, and in what colour. Filled by the client from server messages and
 * read by the glow mixins every frame, so lookups are plain hash lookups. Contains no client-only classes.
 */
public final class ClientGlow {
    public static final int FAMILIAR = 0xFFC94C;

    private static Set<UUID> familiars = new HashSet<>();
    private static Map<Integer, Integer> leak = new HashMap<>();

    private ClientGlow() {}

    /** Outline colour for this entity, or -1 for none. Own familiars win over Mana Leak colours. */
    public static int colour(Entity e) {
        if (!familiars.isEmpty() && familiars.contains(e.getUUID())) return FAMILIAR;
        if (!leak.isEmpty()) {
            Integer c = leak.get(e.getId());
            if (c != null) return c;
        }
        return -1;
    }

    public static void setFamiliars(Set<UUID> ids) {
        familiars = ids;
    }

    public static void setLeak(Map<Integer, Integer> hits) {
        leak = hits;
    }

    public static void clear() {
        familiars = new HashSet<>();
        leak = new HashMap<>();
    }
}
