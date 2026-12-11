package com.mtfamiliars.item;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Visual-only item representing a familiar's parchment inside the familiar inventory. */
public class FamiliarParchmentItem extends Item {
    public FamiliarParchmentItem(Properties props) {
        super(props);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
