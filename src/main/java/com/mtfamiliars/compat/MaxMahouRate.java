package com.mtfamiliars.compat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mtfamiliars.Config;
import com.mtfamiliars.MahouFamiliars;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;

/**
 * /maxmahourate X: spending X mahou gives 1 max mahou (spending 3X gives 3, and so on, carried over between casts).
 * Replaces Mahou Tsukai's own growth formula (its counter, ratio and diminishing returns) while it's set; Mahou
 * Tsukai's max mahou cap still applies. Saved in the server config (maxMahouRate); 0 or "default" turns it off.
 */
public final class MaxMahouRate {
    private static final String[] MANAGERS = {
            "stepsword.mahoutsukai.capability.mahou.PlayerManaManager", // 1.20.1
            "stepsword.mahoutsukai.mana.PlayerManaManager"              // 1.21.1
    };
    private static boolean tried;
    private static Method getPlayerMahou, getCounter, setCounter, increaseMaxMana, updateClientMahou;

    private MaxMahouRate() {}

    public static int rate() {
        try {
            return Config.MAX_MAHOU_RATE.get();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void registerCommand(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("maxmahourate")
                .requires(s -> s.hasPermission(2))
                .executes(c -> {
                    int r = rate();
                    c.getSource().sendSuccess(() -> r > 0
                            ? Component.translatable("msg.mahou_familiars.max_mahou_rate_is", r)
                            : Component.translatable("msg.mahou_familiars.max_mahou_rate_default"), false);
                    return r;
                })
                .then(Commands.literal("default").executes(c -> set(c.getSource(), 0)))
                .then(Commands.argument("mahou", IntegerArgumentType.integer(1))
                        .executes(c -> set(c.getSource(), IntegerArgumentType.getInteger(c, "mahou")))));
    }

    private static int set(CommandSourceStack src, int value) {
        Config.MAX_MAHOU_RATE.set(value);
        try {
            Config.MAX_MAHOU_RATE.save();
        } catch (Throwable ignored) {
        }
        src.sendSuccess(() -> (value > 0
                ? Component.translatable("msg.mahou_familiars.max_mahou_rate_set", value)
                : Component.translatable("msg.mahou_familiars.max_mahou_rate_default")).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static synchronized boolean init() {
        if (tried) return increaseMaxMana != null;
        tried = true;
        try {
            getPlayerMahou = Class.forName("stepsword.mahoutsukai.util.Utils").getMethod("getPlayerMahou", Player.class);
            Class<?> mahou = getPlayerMahou.getReturnType();
            getCounter = mahou.getMethod("getManaToUseCounter");
            setCounter = mahou.getMethod("setManaToUseCounter", int.class);
            for (String name : MANAGERS) {
                try {
                    Class<?> pm = Class.forName(name);
                    increaseMaxMana = pm.getMethod("increaseMaxMana", Player.class, int.class);
                    updateClientMahou = pm.getMethod("updateClientMahou", ServerPlayer.class, mahou);
                    break;
                } catch (ClassNotFoundException ignored) {
                }
            }
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.warn("Couldn't hook Mahou Tsukai's max mahou growth; /maxmahourate has no effect", t);
            increaseMaxMana = null;
        }
        return increaseMaxMana != null;
    }

    /**
     * Called (from MaxMahouRateMixin) instead of Mahou Tsukai's updateManaCounter when a rate is set.
     * Returns true if it handled the spending.
     */
    public static boolean onSpent(ServerPlayer p, int spent) {
        int rate = rate();
        if (rate <= 0 || spent <= 0 || !init()) return false;
        try {
            Object mahou = getPlayerMahou.invoke(null, p);
            if (mahou == null) return true;
            // The counter is "mahou still to spend before the next point". Old counters from Mahou Tsukai's own rule
            // can be bigger than the new rate: clamp so the new rate takes effect straight away.
            long left = Math.min((int) getCounter.invoke(mahou), rate);
            if (left <= 0) left = rate;
            left -= spent;
            int gained = 0;
            if (left <= 0) {
                long over = -left;
                gained = (int) Math.min(Integer.MAX_VALUE, 1 + over / rate);
                left = rate - over % rate;
            }
            setCounter.invoke(mahou, (int) left);
            if (gained > 0) increaseMaxMana.invoke(null, p, gained);
            updateClientMahou.invoke(null, p, mahou);
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.warn("Max mahou growth failed", t);
            return false;
        }
        return true;
    }
}
