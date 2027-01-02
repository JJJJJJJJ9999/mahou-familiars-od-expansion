package com.mtfamiliars.mixin;

import com.mtfamiliars.od.ClientGlow;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client only: the outline colour for familiars (gold) and Mana Leak detections (by entity kind). */
@Mixin(Entity.class)
public abstract class EntityTeamColorMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void mahouFamiliars$glowColour(CallbackInfoReturnable<Integer> cir) {
        Entity self = (Entity) (Object) this;
        if (!self.level().isClientSide) return;
        int c = ClientGlow.colour(self);
        if (c >= 0) cir.setReturnValue(c);
    }
}
