package com.mtfamiliars.block;

import com.mtfamiliars.network.Network;
import com.mtfamiliars.od.OdProtocol;
import com.mtfamiliars.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Spawn boundary circle: drawn on the ground, it raises spawning in the chunk it sits in (see SpawnCircles).
 * Right-click it with an empty hand to set how many creatures it brings per second (its caster only).
 */
public class SpawnCircleBlock extends Block implements EntityBlock {
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

    public SpawnCircleBlock(Properties props) {
        super(props);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        return openMenu(level, pos, player) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    /**
     * Crouch + right-click the circle with anything in hand (plain right-click needs an empty hand): opens its
     * controls. Returns true if this was a Spawn circle, so the click is used up.
     */
    public static boolean onCrouchClick(Player player, Level level, BlockPos pos, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()) return false;
        if (!(level.getBlockEntity(pos) instanceof SpawnCircleBlockEntity)) return false;
        if (!level.isClientSide) openMenu(level, pos, player);
        return true;
    }

    private static boolean openMenu(Level level, BlockPos pos, Player player) {
        if (!(level.getBlockEntity(pos) instanceof SpawnCircleBlockEntity circle) || !(player instanceof ServerPlayer sp)) return false;
        if (!circle.canControl(sp)) {
            sp.displayClientMessage(Component.translatable("msg.mahou_familiars.spawn_not_yours").withStyle(ChatFormatting.RED), true);
            return true;
        }
        Network.sendOd(sp, OdProtocol.build(OdProtocol.S_SPAWN_CIRCLE, buf -> {
            buf.writeLong(pos.asLong());
            buf.writeFloat(circle.rate());
            buf.writeVarInt(circle.halfWidth());
            buf.writeVarInt(circle.height());
        }));
        return true;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(3) != 0) return;
        double a = random.nextDouble() * Math.PI * 2, r = 0.35 + random.nextDouble() * 0.15;
        level.addParticle(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5 + Math.cos(a) * r, pos.getY() + 0.1,
                pos.getZ() + 0.5 + Math.sin(a) * r, 0, 0.02, 0);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SpawnCircleBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlocks.SPAWN_CIRCLE_ENTITY.get()) return null;
        return (lvl, pos, st, be) -> ((SpawnCircleBlockEntity) be).serverTick();
    }
}
