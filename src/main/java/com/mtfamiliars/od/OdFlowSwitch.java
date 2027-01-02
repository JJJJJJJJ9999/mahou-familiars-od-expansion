package com.mtfamiliars.od;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mtfamiliars.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /odflowenabled true|false (operators): turns Od flow on or off for the whole server.
 * False: every player's Od flow is forced off and nobody can switch it on (the H key, the Od Flow menu and the Od
 * modes all stay off). True: players can use Od flow again. Saved in the server config (odFlowEnabled).
 */
public final class OdFlowSwitch {
    private OdFlowSwitch() {}

    public static boolean enabled() {
        try {
            return Config.OD_FLOW_ENABLED.get();
        } catch (Throwable t) {
            return true;
        }
    }

    public static void registerCommand(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("odflowenabled")
                .requires(s -> s.hasPermission(2))
                .executes(c -> {
                    boolean on = enabled();
                    c.getSource().sendSuccess(() -> Component.translatable(on
                            ? "msg.mahou_familiars.od_flow_enabled_is_on"
                            : "msg.mahou_familiars.od_flow_enabled_is_off"), false);
                    return on ? 1 : 0;
                })
                .then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(c -> set(c.getSource(), BoolArgumentType.getBool(c, "enabled")))));
    }

    private static int set(CommandSourceStack src, boolean on) {
        Config.OD_FLOW_ENABLED.set(on);
        try {
            Config.OD_FLOW_ENABLED.save();
        } catch (Throwable ignored) {
        }
        // Everyone online: switch off if disabled, and send the new setting so their Od Flow menu hides or shows.
        for (ServerPlayer p : src.getServer().getPlayerList().getPlayers()) {
            if (!on) OdManager.setFlow(p, false);
            OdManager.sendSelf(p, OdManager.get(p));
        }
        src.sendSuccess(() -> Component.translatable(on
                ? "msg.mahou_familiars.od_flow_enabled_set_on"
                : "msg.mahou_familiars.od_flow_enabled_set_off").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }
}
