package com.mtfamiliars.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** When each side of a Tangible Boundary wall block was last bumped (game time), for MahouRenderCull. */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.tile.boundary.InvisibleBarrierBlockTileEntity", remap = false)
public interface BarrierTimesAccessor {
    @Accessor(value = "timeN", remap = false)
    long getMtfTimeN();

    @Accessor(value = "timeE", remap = false)
    long getMtfTimeE();

    @Accessor(value = "timeW", remap = false)
    long getMtfTimeW();

    @Accessor(value = "timeS", remap = false)
    long getMtfTimeS();

    @Accessor(value = "timeU", remap = false)
    long getMtfTimeU();

    @Accessor(value = "timeD", remap = false)
    long getMtfTimeD();
}
