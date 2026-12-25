package com.mtfamiliars.mixin;

import com.mtfamiliars.client.od.OdLight;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Od Leak glow on creatures and items (see OdLight). */
@Mixin(EntityRenderer.class)
public abstract class OdEntityLightMixin {
    @Inject(method = "getBlockLightLevel", at = @At("RETURN"), cancellable = true, require = 0)
    private void mahouFamiliars$odGlow(Entity entity, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        if (cir.getReturnValueI() < OdLight.LEVEL && OdLight.isLit(pos)) cir.setReturnValue(OdLight.LEVEL);
    }
}
