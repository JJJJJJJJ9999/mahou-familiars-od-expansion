package com.mtfamiliars.compat;

import com.google.common.collect.Multimap;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Reads Mahou Tsukai's player contracts. A contract between A and B may be stored either way round, so both
 * directions are checked (as Mahou Tsukai's own {@code doesContractExist} does). Works on both 1.20.1 and 1.21.1.
 */
public final class ContractCompat {
    private static boolean tried;
    @Nullable private static Method getWorldMahou;      // 1.21.1: Utils.getWorldMahou(Level)
    @Nullable private static Constructor<?> savedData;  // 1.20.1: new MahouSavedData(Level)
    @Nullable private static Field contractsField;

    private ContractCompat() {}

    private static void init() {
        if (tried) return;
        tried = true;
        try {
            getWorldMahou = Class.forName("stepsword.mahoutsukai.util.Utils").getMethod("getWorldMahou", Level.class);
            contractsField = getWorldMahou.getReturnType().getField("playerContracts");
            return;
        } catch (Throwable ignored) {
            getWorldMahou = null;
        }
        try {
            Class<?> c = Class.forName("stepsword.mahoutsukai.capability.worldsave.MahouSavedData");
            savedData = c.getConstructor(Level.class);
            contractsField = c.getField("playerContracts");
        } catch (Throwable ignored) {
            savedData = null;
            contractsField = null;
        }
    }

    @SuppressWarnings("unchecked")
    @Nullable
    private static Multimap<UUID, UUID> contracts(Level level) {
        init();
        if (contractsField == null) return null;
        try {
            Object data = getWorldMahou != null ? getWorldMahou.invoke(null, level) : savedData.newInstance(level);
            return data == null ? null : (Multimap<UUID, UUID>) contractsField.get(data);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Everyone contracted with {@code player}, whichever way the contract was stored. */
    public static Set<UUID> contractedWith(Level level, @Nullable UUID player) {
        Set<UUID> out = new HashSet<>();
        if (player == null) return out;
        Multimap<UUID, UUID> m = contracts(level);
        if (m == null) return out;
        for (Map.Entry<UUID, UUID> e : m.entries()) {
            if (player.equals(e.getKey())) out.add(e.getValue());
            else if (player.equals(e.getValue())) out.add(e.getKey());
        }
        out.remove(player);
        return out;
    }

    public static boolean areContracted(Level level, @Nullable UUID a, @Nullable UUID b) {
        if (a == null || b == null) return false;
        Multimap<UUID, UUID> m = contracts(level);
        return m != null && (m.containsEntry(a, b) || m.containsEntry(b, a));
    }
}
