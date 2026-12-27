package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.TangibleSize;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Tangible Boundary resized with Shift + right-click uses its own size instead of the config one. */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.tile.boundary.TangibleBoundaryMahoujinTileEntity", remap = false)
public abstract class TangibleRadiusMixin {
    @Inject(method = "getBarrierRadius", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void mahouFamiliars$ownSize(CallbackInfoReturnable<Integer> cir) {
        if ((Object) this instanceof BlockEntity be) {
            int r = TangibleSize.stored(be);
            if (r > 0) cir.setReturnValue(r);
        }
    }
}
