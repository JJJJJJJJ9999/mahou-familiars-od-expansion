package com.mtfamiliars.od;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mtfamiliars.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * /odregenscale true|false (operators): passive mahou regeneration that scales with max mahou. It only applies while
 * Od flow is turned off for the whole server (/odflowenabled false). Saved in the server config (odRegenScale).
 * Rate: 200 mahou/s at 1,000 max mahou, 4,000/s at 10,000, and it keeps rising in a straight line past that.
 */
public final class OdRegenScale {
    private static final double RATE_AT_1K = 200.0;
    private static final double RATE_AT_10K = 4000.0;
    private static final double PER_MAHOU = (RATE_AT_10K - RATE_AT_1K) / 9000.0;

    private OdRegenScale() {}

    /** Mahou per second for this much max mahou (never below 0). */
    public static double rate(int maxMahou) {
        return Math.max(0.0, RATE_AT_1K + (maxMahou - 1000) * PER_MAHOU);
    }

    public static boolean enabled() {
        try {
            return Config.OD_REGEN_SCALE.get();
        } catch (Throwable t) {
            return false;
        }
    }

    /** The scaled regen runs now: it's switched on, and Od flow is off for the whole server. */
    public static boolean applies() {
        return enabled() && !OdFlowSwitch.enabled();
    }

    public static void registerCommand(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("odregenscale")
                .requires(s -> s.hasPermission(2))
                .executes(c -> {
                    boolean on = enabled();
                    c.getSource().sendSuccess(() -> Component.translatable(on
                            ? "msg.mahou_familiars.od_regen_scale_is_on"
                            : "msg.mahou_familiars.od_regen_scale_is_off"), false);
                    return on ? 1 : 0;
                })
                .then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(c -> set(c.getSource(), BoolArgumentType.getBool(c, "enabled")))));
    }

    private static int set(CommandSourceStack src, boolean on) {
        Config.OD_REGEN_SCALE.set(on);
        try {
            Config.OD_REGEN_SCALE.save();
        } catch (Throwable ignored) {
        }
        src.sendSuccess(() -> Component.translatable(on
                ? "msg.mahou_familiars.od_regen_scale_set_on"
                : "msg.mahou_familiars.od_regen_scale_set_off").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }
}
