package com.mtfamiliars.item;

import com.mtfamiliars.od.OdAllocation;
import com.mtfamiliars.od.OdManager;
import com.mtfamiliars.od.OdPart;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * Od Talisman: stores an Od flow allocation.
 * <ul>
 *   <li>Right-click: save your current allocation into it.</li>
 *   <li>Left-click: load the saved allocation.</li>
 *   <li>Sneak + right-click: rename it (free).</li>
 * </ul>
 */
public class OdTalismanItem extends Item {
    private static final String TAG = "OdAllocation";

    /** Set by the client: opens the rename screen. */
    public static Consumer<InteractionHand> openRename = h -> {};

    public OdTalismanItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (level.isClientSide) openRename.accept(hand);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (player instanceof ServerPlayer sp) OdManager.saveTalisman(sp, stack);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return readAlloc(stack) != null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        OdAllocation a = readAlloc(stack);
        if (a == null) {
            tooltip.add(Component.translatable("item.mahou_familiars.od_talisman.empty").withStyle(ChatFormatting.GRAY));
        } else {
            for (OdPart part : OdPart.values()) {
                tooltip.add(Component.translatable(part.langKey()).append(": " + a.get(part) + "%").withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        }
        tooltip.add(Component.translatable("item.mahou_familiars.od_talisman.desc1").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.mahou_familiars.od_talisman.desc2").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.mahou_familiars.od_talisman.desc3").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Nullable
    public static OdAllocation readAlloc(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        CompoundTag tag = data.copyTag();
        if (!tag.contains(TAG)) return null;
        return OdAllocation.of(tag.getIntArray(TAG));
    }

    public static void writeAlloc(ItemStack stack, OdAllocation alloc) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putIntArray(TAG, alloc.toArray()));
    }

    public static void rename(ItemStack stack, String name) {
        String trimmed = name.strip();
        if (trimmed.isEmpty()) stack.remove(DataComponents.CUSTOM_NAME);
        else stack.set(DataComponents.CUSTOM_NAME, Component.literal(trimmed));
    }
}
