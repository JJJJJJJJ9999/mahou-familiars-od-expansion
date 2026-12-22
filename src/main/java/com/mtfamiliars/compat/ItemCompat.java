package com.mtfamiliars.compat;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Unbreakable;

/** Item helpers that differ between Minecraft versions (1.21.1: data components). */
public final class ItemCompat {
    private ItemCompat() {}

    public static ItemStack unbreakable(ItemStack stack) {
        stack.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        return stack;
    }
}
