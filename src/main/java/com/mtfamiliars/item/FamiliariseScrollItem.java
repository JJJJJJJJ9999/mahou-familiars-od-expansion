package com.mtfamiliars.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Familiarise scroll. The actual binding happens in FamiliarEvents#onEntityInteract so it also
 * works on mobs that have their own right-click behaviour (villagers, horses...). Using it on air or
 * a block does nothing and never consumes it.
 */
public class FamiliariseScrollItem extends Item {
    public FamiliariseScrollItem(Properties props) {
        super(props);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.mahou_familiars.familiarise_scroll.desc1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.mahou_familiars.familiarise_scroll.desc2").withStyle(ChatFormatting.DARK_PURPLE));
        tooltip.add(Component.translatable("item.mahou_familiars.familiarise_scroll.desc3").withStyle(ChatFormatting.GRAY));
    }
}
