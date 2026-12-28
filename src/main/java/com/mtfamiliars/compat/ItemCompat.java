package com.mtfamiliars.compat;

import net.minecraft.world.item.ItemStack;

/** Item helpers that differ between Minecraft versions (1.20.1: NBT tags). */
public final class ItemCompat {
    private ItemCompat() {}

    public static ItemStack unbreakable(ItemStack stack) {
        stack.getOrCreateTag().putBoolean("Unbreakable", true);
        return stack;
    }
}
