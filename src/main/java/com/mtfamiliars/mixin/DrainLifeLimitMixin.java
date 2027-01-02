package com.mtfamiliars.mixin;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Mahou Tsukai limits how many Drain Life boundaries one caster can have running (its active-circle limit). This
 * lifts that limit for Drain Life boundaries, so you can place as many as you like; other circles keep theirs.
 */
@Pseudo
@Mixin(targets = {"stepsword.mahoutsukai.config.ActiveCircleConfig", "stepsword.mahoutsukai.mana.ActiveCircleConfig"}, remap = false)
public abstract class DrainLifeLimitMixin {
    @Inject(method = "tryToOperate", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void mahouFamiliars$noDrainLifeLimit(BlockEntity be, UUID caster, CallbackInfoReturnable<Boolean> cir) {
        if (be != null && be.getClass().getName().equals("stepsword.mahoutsukai.tile.boundary.DrainLifeBoundaryMahoujinTileEntity")) {
            cir.setReturnValue(true);
        }
    }
}
