package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.TangibleWall;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets TangibleWall know about every active Mahou Tsukai tangible boundary (position, radius, caster, whitelist)
 * while it ticks. Skipped quietly if Mahou Tsukai is missing or changes.
 */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.tile.boundary.BoundaryMahoujinTileEntity", remap = false)
public abstract class TangibleBoundaryTickMixin {
    @Inject(method = "tick", at = @At("HEAD"), remap = false, require = 0)
    private void mahouFamiliars$trackTangible(CallbackInfo ci) {
        TangibleWall.track(this);
    }
}
