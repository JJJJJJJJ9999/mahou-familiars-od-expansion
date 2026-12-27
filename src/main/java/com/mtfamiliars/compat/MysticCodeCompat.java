package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.familiar.FamiliarManager;
import com.mtfamiliars.registry.ModItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

import java.lang.reflect.Method;

/**
 * Lets the Familiarise scroll be slotted into Mahou Tsukai Mystic Codes like the mod's own spell scrolls.
 * <ul>
 *   <li>Mystic Code - First Sorcery: casts Familiarise on the creature you look at without using up the scroll,
 *       costing 1 durability per successful bind, like the other scrolls it holds.</li>
 *   <li>Plain Mystic Code: casts it the same way but uses up one scroll per successful bind.</li>
 * </ul>
 * The slots only take Mahou Tsukai {@code SpellScroll}s, so {@code MysticCodeSlotMixin} also lets our scroll in.
 * Casting hooks the release of the Mystic Code (the moment Mahou Tsukai casts the slotted scroll) and cancels Mahou
 * Tsukai's own handling, which would ignore a non-SpellScroll item anyway. Everything is reflective: without
 * Mahou Tsukai, or if it changes, this does nothing.
 */
public final class MysticCodeCompat {
    private static boolean tried, ready;
    private static Class<?> mysticCode, firstSorcery;
    private static Method getInventory, getSlot, saveToStack, triggerUpdate, consumesScroll;

    private MysticCodeCompat() {}

    private static boolean init() {
        if (tried) return ready;
        tried = true;
        try {
            mysticCode = Class.forName("stepsword.mahoutsukai.item.mysticcode.MysticCode");
            firstSorcery = Class.forName("stepsword.mahoutsukai.item.mysticcode.MysticCodeFirstSorcery");
            getInventory = Class.forName("stepsword.mahoutsukai.util.Utils").getMethod("getMCInventory", ItemStack.class);
            getSlot = mysticCode.getMethod("getSlot", ItemStack.class);
            saveToStack = mysticCode.getMethod("saveCapabilityToStack", ItemStack.class);
            triggerUpdate = mysticCode.getMethod("triggerUpdate", ServerPlayer.class, ItemStack.class);
            try {
                consumesScroll = mysticCode.getMethod("consumesScroll");
            } catch (NoSuchMethodException ignored) {
                consumesScroll = null; // 1.20.1: First Sorcery keeps its scrolls, the plain Mystic Code uses them up.
            }
            ready = true;
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.info("Mahou Tsukai mystic codes not found; Familiarise scrolls can't be slotted into them");
        }
        return ready;
    }

    public static boolean isMysticCode(ItemStack stack) {
        return !stack.isEmpty() && init() && mysticCode.isInstance(stack.getItem());
    }

    private static boolean keepsScroll(Item code) {
        if (consumesScroll != null) {
            try {
                return !(Boolean) consumesScroll.invoke(code);
            } catch (Throwable ignored) {
            }
        }
        return firstSorcery.isInstance(code);
    }

    /**
     * Spawn Scroll cast from a Mystic Code: draws a Spawn circle on top of the block you're looking at (up to 8
     * blocks away). Returns true when a circle was drawn.
     */
    private static boolean drawSpawnCircleLookedAt(ServerPlayer sp) {
        net.minecraft.world.phys.Vec3 eye = sp.getEyePosition();
        net.minecraft.world.phys.Vec3 end = eye.add(sp.getViewVector(1.0f).scale(8.0));
        net.minecraft.world.phys.BlockHitResult hit = sp.level().clip(new net.minecraft.world.level.ClipContext(eye, end,
                net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, sp));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("msg.mahou_familiars.spawn_no_block")
                    .withStyle(net.minecraft.ChatFormatting.RED), true);
            return false;
        }
        net.minecraft.core.BlockPos pos = hit.getBlockPos();
        if (!sp.level().getBlockState(pos).canBeReplaced()) pos = pos.above();
        if (!sp.level().getBlockState(pos).canBeReplaced() || !sp.level().getBlockState(pos.below())
                .isFaceSturdy(sp.level(), pos.below(), net.minecraft.core.Direction.UP) || !sp.mayBuild()) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("msg.mahou_familiars.spawn_no_block")
                    .withStyle(net.minecraft.ChatFormatting.RED), true);
            return false;
        }
        com.mtfamiliars.item.SpawnScrollItem.place(sp.level(), pos, sp);
        return true;
    }

    /**
     * Called when a living entity stops using an item. Returns true when this was a Mystic Code with a Familiarise
     * scroll selected; the caller then cancels the event so Mahou Tsukai doesn't handle the release itself.
     */
    public static boolean onRelease(LivingEntity user, ItemStack code) {
        if (!isMysticCode(code)) return false;
        try {
            IItemHandler inv = (IItemHandler) getInventory.invoke(null, code);
            if (inv == null) return false;
            int slot = (Integer) getSlot.invoke(null, code);
            if (slot < 0 || slot >= 3 || slot >= inv.getSlots()) return false;
            ItemStack scroll = inv.getStackInSlot(slot);
            boolean spawn = scroll.is(ModItems.SPAWN_SCROLL.get());
            if (!spawn && !scroll.is(ModItems.FAMILIARISE_SCROLL.get())) return false;
            if (!(user instanceof ServerPlayer sp)) return true; // client: just skip Mahou Tsukai's release

            if (spawn ? drawSpawnCircleLookedAt(sp) : FamiliarManager.familiariseLookedAt(sp)) {
                if (!keepsScroll(code.getItem()) && !sp.getAbilities().instabuild) {
                    ItemStack left = scroll.copy();
                    left.shrink(1);
                    if (inv instanceof IItemHandlerModifiable mod) mod.setStackInSlot(slot, left);
                    else inv.extractItem(slot, 1, false);
                }
                if (code.isDamageableItem() && !sp.getAbilities().instabuild) {
                    InteractionHand hand = sp.getUsedItemHand();
                    code.hurtAndBreak(1, sp, LivingEntity.getSlotForHand(hand));
                }
            }
            if (!code.isEmpty()) {
                saveToStack.invoke(code.getItem(), code);
                triggerUpdate.invoke(null, sp, code);
            }
            return true;
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.warn("Failed to cast Familiarise from a Mahou Tsukai mystic code", t);
            return false;
        }
    }
}
