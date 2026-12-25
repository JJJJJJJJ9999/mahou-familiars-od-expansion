package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;

/**
 * Reads and spends a player's mahou through Mahou Tsukai's own code (looked up by reflection so the addon
 * builds without the Mahou Tsukai jar):
 * <ul>
 *   <li>{@code stepsword.mahoutsukai.util.Utils#getPlayerMahou(Player)} -> {@code IMahou#getMaxMana()}</li>
 *   <li>{@code PlayerManaManager#hasMana / drainMana / countMana} (package {@code capability.mahou} on 1.20.1,
 *       {@code mana} on 1.21.1). These include attuned gems and sync the mahou bar to the client.</li>
 * </ul>
 * If something is missing, max mahou reads as 0 and spending is free (a warning is logged once).
 */
public final class MahouCompat {
    private static final String UTILS = "stepsword.mahoutsukai.util.Utils";
    private static final String[] MANA_MANAGERS = {
            "stepsword.mahoutsukai.capability.mahou.PlayerManaManager", // 1.20.1
            "stepsword.mahoutsukai.mana.PlayerManaManager",             // 1.21.1
    };

    private static boolean initialised;
    private static boolean warned;
    private static Method getPlayerMahou;
    private static Method getMaxMana;
    private static Method hasMana;
    private static Method drainMana;
    private static Method countMana;
    private static Method getStoredMana;
    private static Method setStoredMana;
    private static Method updateClientMahou;

    private MahouCompat() {}

    public static int getMaxMahou(Player player) {
        init();
        if (getPlayerMahou == null || getMaxMana == null) return 0;
        try {
            Object mahou = getPlayerMahou.invoke(null, player);
            return mahou == null ? 0 : ((Number) getMaxMana.invoke(mahou)).intValue();
        } catch (Throwable t) {
            warn(t);
            return 0;
        }
    }

    /** @return the mahou the player can spend (including attuned gems), or -1 if unknown. */
    public static int getStoredMahou(Player player) {
        init();
        if (countMana == null) return -1;
        try {
            return ((Number) countMana.invoke(null, player)).intValue();
        } catch (Throwable t) {
            warn(t);
            return -1;
        }
    }

    /**
     * Spends mahou. Returns false only if the player definitely has too little.
     * Creative players and a missing Mahou Tsukai hook make it free.
     */
    public static boolean trySpend(Player player, int amount) {
        if (amount <= 0 || player.getAbilities().instabuild) return true;
        init();
        if (hasMana == null || drainMana == null) return true;
        try {
            if (!(Boolean) hasMana.invoke(null, player, amount)) return false;
            drainMana.invoke(null, player, amount, false, false);
            return true;
        } catch (Throwable t) {
            warn(t);
            return true;
        }
    }

    /** Adds mahou (Od) up to the player's max and updates their mahou bar. Used by the Head's Od regen. */
    public static void addMahou(net.minecraft.server.level.ServerPlayer player, int amount) {
        addMahou(player, amount, true);
    }

    /**
     * @param sync send the mahou bar update now. Mahou Tsukai's update packet carries the player's whole mahou state,
     *             so the Head regen only sends it every 5 seconds (Mahou Tsukai also sends it on its own regen).
     */
    public static void addMahou(net.minecraft.server.level.ServerPlayer player, int amount, boolean sync) {
        if (amount <= 0) return;
        init();
        if (getPlayerMahou == null || getMaxMana == null || getStoredMana == null || setStoredMana == null) return;
        try {
            Object mahou = getPlayerMahou.invoke(null, player);
            if (mahou == null) return;
            int max = ((Number) getMaxMana.invoke(mahou)).intValue();
            int stored = ((Number) getStoredMana.invoke(mahou)).intValue();
            if (stored >= max) return;
            setStoredMana.invoke(mahou, Math.min(max, stored + amount));
            if (sync && updateClientMahou != null) updateClientMahou.invoke(null, player, mahou);
        } catch (Throwable t) {
            warn(t);
        }
    }

    /** Mahou stored in the player's own pool (not gems), or -1 if it can't be read. */
    public static int getPool(net.minecraft.server.level.ServerPlayer player) {
        init();
        if (getPlayerMahou == null || getStoredMana == null) return -1;
        try {
            Object mahou = getPlayerMahou.invoke(null, player);
            return mahou == null ? -1 : ((Number) getStoredMana.invoke(mahou)).intValue();
        } catch (Throwable t) {
            warn(t);
            return -1;
        }
    }

    /** Sets the player's own mahou pool and updates their mahou bar. */
    public static void setPool(net.minecraft.server.level.ServerPlayer player, int value) {
        init();
        if (getPlayerMahou == null || setStoredMana == null) return;
        try {
            Object mahou = getPlayerMahou.invoke(null, player);
            if (mahou == null) return;
            setStoredMana.invoke(mahou, Math.max(0, value));
            if (updateClientMahou != null) updateClientMahou.invoke(null, player, mahou);
        } catch (Throwable t) {
            warn(t);
        }
    }

    private static void warn(Throwable t) {
        if (!warned) {
            warned = true;
            MahouFamiliars.LOGGER.warn("Could not access Mahou Tsukai mahou", t);
        }
    }

    private static synchronized void init() {
        if (initialised) return;
        initialised = true;
        try {
            Class<?> utils = Class.forName(UTILS);
            getPlayerMahou = utils.getMethod("getPlayerMahou", Player.class);
            getMaxMana = getPlayerMahou.getReturnType().getMethod("getMaxMana");
            getStoredMana = getPlayerMahou.getReturnType().getMethod("getStoredMana");
            setStoredMana = getPlayerMahou.getReturnType().getMethod("setStoredMana", int.class);
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.warn("Mahou Tsukai max mahou not found; familiar slots stay at the base amount", t);
        }
        for (String name : MANA_MANAGERS) {
            try {
                Class<?> pm = Class.forName(name);
                hasMana = pm.getMethod("hasMana", Player.class, int.class);
                drainMana = pm.getMethod("drainMana", Player.class, int.class, boolean.class, boolean.class);
                countMana = pm.getMethod("countMana", Player.class);
                for (Method m : pm.getMethods()) {
                    if (m.getName().equals("updateClientMahou") && m.getParameterCount() == 2) updateClientMahou = m;
                }
                MahouFamiliars.LOGGER.info("Hooked Mahou Tsukai mana via {}", name);
                return;
            } catch (Throwable ignored) {
                hasMana = drainMana = countMana = null;
            }
        }
        MahouFamiliars.LOGGER.warn("Mahou Tsukai PlayerManaManager not found; reviving familiars will be free");
    }
}
