package com.mtfamiliars.item;

import com.mtfamiliars.block.SpawnCircleBlockEntity;
import com.mtfamiliars.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Spawn Scroll, a boundary scroll like Mahou Tsukai's Tangible Boundary scroll: right-click the top of a block to
 * draw an active Spawn circle there (the scroll is used up). The circle raises spawning in its chunk.
 */
public class SpawnScrollItem extends Item {
    public SpawnScrollItem(Properties props) {
        super(props);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.mahou_familiars.spawn_scroll.desc1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.mahou_familiars.spawn_scroll.desc2").withStyle(ChatFormatting.DARK_GREEN));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getClickedFace() != Direction.UP) return InteractionResult.PASS;
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos().above();
        if (!level.getBlockState(pos).canBeReplaced()) return InteractionResult.FAIL;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        Player player = ctx.getPlayer();
        place(level, pos, player);
        if (player == null || !player.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    /** Draws an active Spawn circle at {@code pos} for {@code caster}. */
    public static void place(Level level, BlockPos pos, Player caster) {
        BlockState circle = ModBlocks.SPAWN_CIRCLE.get().defaultBlockState();
        level.setBlock(pos, circle, 3);
        if (level.getBlockEntity(pos) instanceof SpawnCircleBlockEntity be && caster != null) be.setOwner(caster.getUUID());
        if (level instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 30, 0.5, 0.05, 0.5, 0.0);
            sl.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 40, 0.6, 0.2, 0.6, 0.6);
        }
        level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.8f, 0.9f);
        if (caster != null) caster.displayClientMessage(Component.translatable("msg.mahou_familiars.spawn_placed").withStyle(ChatFormatting.GREEN), true);
    }
}
