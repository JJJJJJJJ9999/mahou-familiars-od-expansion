package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Caps Mahou Tsukai's Caliburn at 100 attack damage (NeoForge 1.21.1). The damage lives in a "sword" data component
 * that Clarent and Morgan use too, so only stacks that are actually Caliburn are clamped: in your hands every tick,
 * just before you hit something or fire its beam, and across your whole inventory once a second.
 */
public final class CaliburnCompat {
    public static final float MAX_CALIBURN_DAMAGE = 100.0f;

    private static boolean tried;
    private static Item caliburn;
    private static Class<?> swordData;
    private static Field attackDamage;
    private static Method copy;
    @Nullable
    private static Method updateAttr;

    private CaliburnCompat() {}

    private static boolean init() {
        if (tried) return caliburn != null;
        tried = true;
        try {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mahoutsukai", "caliburn"));
            if (item == null || item == Items.AIR) return false;
            swordData = Class.forName("stepsword.mahoutsukai.datacomponents.sword.SwordMahou");
            attackDamage = swordData.getField("attackDamage");
            copy = swordData.getMethod("copy");
            try {
                updateAttr = Class.forName("stepsword.mahoutsukai.item.caliburn.Caliburn")
                        .getMethod("updateAttr", ItemStack.class, Player.class, EquipmentSlot.class);
            } catch (Throwable ignored) {
                updateAttr = null;
            }
            caliburn = item;
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.info("Mahou Tsukai Caliburn not found; its damage cap is off");
        }
        return caliburn != null;
    }

    /** Clamps one stack if it's a Caliburn above the cap. {@code slot} (if held) refreshes its attack attributes. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void clamp(ItemStack stack, @Nullable Player player, @Nullable EquipmentSlot slot) {
        if (stack.isEmpty() || !init() || stack.getItem() != caliburn) return;
        try {
            for (TypedDataComponent<?> component : stack.getComponents()) {
                Object value = component.value();
                if (!swordData.isInstance(value)) continue;
                if (attackDamage.getFloat(value) <= MAX_CALIBURN_DAMAGE) return;
                Object capped = copy.invoke(value);
                attackDamage.setFloat(capped, MAX_CALIBURN_DAMAGE);
                stack.set((DataComponentType) component.type(), capped);
                if (player != null && slot != null && updateAttr != null) updateAttr.invoke(null, stack, player, slot);
                return;
            }
        } catch (Throwable ignored) {
        }
    }

    public static void tick(ServerPlayer p) {
        if (!init()) return;
        clamp(p.getMainHandItem(), p, EquipmentSlot.MAINHAND);
        clamp(p.getOffhandItem(), p, EquipmentSlot.OFFHAND);
        if (p.tickCount % 20 == 0) {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) clamp(p.getInventory().getItem(i), null, null);
        }
    }
}
