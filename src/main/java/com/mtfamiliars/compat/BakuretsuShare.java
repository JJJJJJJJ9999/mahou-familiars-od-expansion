package com.mtfamiliars.compat;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Staff of Explosive Od Condensation: its explosion effect (the big blast visual) is sent by Mahou Tsukai in a
 * packet. Mahou Tsukai means to send it to every player within 128 blocks, but it sends it to the caster instead,
 * once for every nearby player. So nobody else ever saw the effect (only the plain vanilla explosion), and the
 * caster's game drew it several times over. Here the caster gets it once, and every other player within 128
 * blocks gets it too. Used by BakuretsuShareMixin; if anything here stops matching Mahou Tsukai, it falls back to
 * Mahou Tsukai's own sending.
 */
public final class BakuretsuShare {
    private static final double RANGE_SQR = 128.0 * 128.0;
    private static final Map<UUID, String> LAST = new HashMap<>();
    private static Method sendTo;
    private static boolean failed;

    private BakuretsuShare() {}

    public static void send(ServerPlayer target, Object packet) {
        try {
            if (sendTo == null) {
                for (Method m : Class.forName("stepsword.mahoutsukai.networking.PacketHandler").getMethods()) {
                    if (m.getName().equals("sendTo") && m.getParameterCount() == 2 && m.getParameterTypes()[0] == ServerPlayer.class) {
                        sendTo = m;
                        break;
                    }
                }
            }
            if (failed || !packet.getClass().getName().equals("stepsword.mahoutsukai.networking.BakuretsuPacket")) {
                sendTo.invoke(null, target, packet);
                return;
            }
            Class<?> c = packet.getClass();
            double x = c.getField("posX").getDouble(packet);
            double y = c.getField("posY").getDouble(packet);
            double z = c.getField("posZ").getDouble(packet);
            // Mahou Tsukai repeats the same send once per nearby player in the same tick: handle the first only.
            String key = target.level().getGameTime() + "|" + x + "|" + y + "|" + z;
            if (key.equals(LAST.put(target.getUUID(), key))) return;
            sendTo.invoke(null, target, packet); // caster: with their own knockback
            Object calm = null;
            for (ServerPlayer p : target.serverLevel().players()) {
                if (p == target || p.distanceToSqr(x, y, z) >= RANGE_SQR) continue;
                if (calm == null) calm = withoutKnockback(packet);
                sendTo.invoke(null, p, calm);
            }
        } catch (Throwable t) {
            if (!failed) LogUtils.getLogger().warn("Mahou Familiars: staff explosion sharing disabled", t);
            failed = true;
            try {
                if (sendTo != null) sendTo.invoke(null, target, packet);
            } catch (Throwable ignored) {
            }
        }
    }

    /** Same explosion, no knockback (Mahou Tsukai only works out knockback for the caster). */
    private static Object withoutKnockback(Object packet) throws Exception {
        Class<?> c = packet.getClass();
        Object copy = c.getConstructor().newInstance();
        for (Field f : c.getFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            f.set(copy, f.get(packet));
        }
        for (String m : new String[]{"motionX", "motionY", "motionZ"}) c.getField(m).setFloat(copy, 0f);
        return copy;
    }
}
