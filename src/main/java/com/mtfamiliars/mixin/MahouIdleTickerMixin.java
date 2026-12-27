package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.MahouIdleTicker;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mahou Tsukai gives every one of its block entities a ticker, even those with nothing to do each tick. A Tangible
 * Boundary wall is thousands of such blocks, so that meant thousands of empty ticks every tick on your client and
 * on the server. Blocks whose block entity doesn't tick now get no ticker at all.
 */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.block.BlockTileEntity", remap = false)
public abstract class MahouIdleTickerMixin {
    @Inject(method = {"m_142354_", "getTicker"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mahouFamiliars$noIdleTicker(Level level, BlockState state, BlockEntityType<?> type,
                                             CallbackInfoReturnable<BlockEntityTicker<?>> cir) {
        if (MahouIdleTicker.idle(this)) cir.setReturnValue(null);
    }
}
