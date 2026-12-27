package com.mtfamiliars.od;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Running on water: with Od Leak active and at least 15,000 max mahou, still water holds you up like ground (hold
 * Shift to sink in). Checked on both sides, since your own movement is worked out on your client.
 */
public final class WaterWalk {
    public static final int MAHOU = 15_000;
    /** Your own state on your client, from the server's Od updates. */
    public static volatile boolean clientCan;

    private WaterWalk() {}

    public static boolean can(Player p) {
        if (p.isShiftKeyDown() || p.isSpectator() || p.getAbilities().flying) return false;
        if (p.level().isClientSide) return clientCan && p.isLocalPlayer();
        if (!(p instanceof ServerPlayer sp)) return false;
        OdData d = OdManager.get(sp);
        return d.flow && d.mode == LeakMode.LEAK && d.lastMaxMahou >= MAHOU;
    }
}
