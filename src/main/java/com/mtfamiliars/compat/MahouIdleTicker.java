package com.mtfamiliars.compat;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Which Mahou Tsukai blocks have a block entity that never ticks (see MahouIdleTickerMixin). */
public final class MahouIdleTicker {
    private static final Map<Class<?>, Boolean> IDLE = new ConcurrentHashMap<>();
    private static volatile Class<?> ticking;
    private static volatile boolean tried;

    private MahouIdleTicker() {}

    public static boolean idle(Object block) {
        return IDLE.computeIfAbsent(block.getClass(), c -> check(block));
    }

    private static boolean check(Object block) {
        try {
            if (!tried) {
                tried = true;
                ticking = Class.forName("stepsword.mahoutsukai.tile.TickingTileEntity");
            }
            if (ticking == null) return false;
            Method m = block.getClass().getMethod("getTileEntityClass");
            Object c = m.invoke(block);
            // Unknown or abstract: keep Mahou Tsukai's ticker to be safe.
            return c instanceof Class<?> cls && cls != Object.class && !ticking.isAssignableFrom(cls)
                    && !java.lang.reflect.Modifier.isAbstract(cls.getModifiers()) && !cls.isInterface();
        } catch (Throwable t) {
            return false;
        }
    }
}
