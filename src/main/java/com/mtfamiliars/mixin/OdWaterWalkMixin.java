package com.mtfamiliars.mixin;

import com.mtfamiliars.od.WaterWalk;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Od Leak at 15,000+ max mahou: stand on and run across water, the way striders walk on lava. */
@Mixin(LivingEntity.class)
public abstract class OdWaterWalkMixin {
    @Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true, require = 0)
    private void mahouFamiliars$runOnWater(FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player p && fluid.is(FluidTags.WATER) && WaterWalk.can(p)) cir.setReturnValue(true);
    }
}
