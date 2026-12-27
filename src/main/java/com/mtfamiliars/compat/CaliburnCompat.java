package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;

/**
 * Caps Mahou Tsukai's Caliburn at 100 attack damage (Forge 1.20.1). Caliburn shares its damage storage with Clarent
 * and Morgan, so only stacks that are actually Caliburn are clamped: in your hands every tick, just before you hit
 * something or fire its beam, and across your whole inventory once a second.
 */
public final class CaliburnCompat {
    public static final float MAX_CALIBURN_DAMAGE = 100.0f;

    private static boolean tried;
    private static Item caliburn;
    private static Method getMahou;
    private static Method getDamage;
    private static Method setDamage;
    private static Method toNbt;

    private CaliburnCompat() {}

    private static boolean init() {
        if (tried) return caliburn != null;
        tried = true;
        try {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("mahoutsukai", "caliburn"));
            if (item == null || item == Items.AIR) return false;
            getMahou = Class.forName("stepsword.mahoutsukai.util.Utils").getMethod("getCaliburnMahou", ItemStack.class);
            Class<?> iface = Class.forName("stepsword.mahoutsukai.capability.caliburn.ICaliburnMahou");
            getDamage = iface.getMethod("getAttackDamage");
            setDamage = iface.getMethod("setAttackDamage", float.class);
            toNbt = Class.forName("stepsword.mahoutsukai.item.spells.projection.PowerConsolidation.Caliburn")
                    .getMethod("setattacktonbt", ItemStack.class, Level.class);
            caliburn = item;
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.info("Mahou Tsukai Caliburn not found; its damage cap is off");
        }
        return caliburn != null;
    }

    /** Clamps one stack if it's a Caliburn above the cap. */
    public static void clamp(ItemStack stack, Level level) {
        if (stack.isEmpty() || !init() || stack.getItem() != caliburn) return;
        try {
            Object mahou = getMahou.invoke(null, stack);
            if (mahou == null) return;
            float dmg = (Float) getDamage.invoke(mahou);
            if (dmg <= MAX_CALIBURN_DAMAGE) return;
            setDamage.invoke(mahou, MAX_CALIBURN_DAMAGE);
            toNbt.invoke(null, stack, level);
        } catch (Throwable ignored) {
        }
    }

    public static void tick(ServerPlayer p) {
        if (!init()) return;
        clamp(p.getMainHandItem(), p.level());
        clamp(p.getOffhandItem(), p.level());
        if (p.tickCount % 20 == 0) {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) clamp(p.getInventory().getItem(i), p.level());
        }
    }
}
