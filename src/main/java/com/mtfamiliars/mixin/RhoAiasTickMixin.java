package com.mtfamiliars.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Rho Aias looked up every entity within 30 blocks (a 60x60x60 area) every tick, on the server and again on every
 * client, to delete incoming projectiles. Now only the server does it (it removes them for everyone), every other
 * tick: a fast arrow still gets nowhere near the shield in between.
 */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.entity.mahoujin.RhoAiasMahoujinEntity", remap = false)
public abstract class RhoAiasTickMixin {
    @Inject(method = "projectileDeletion", remap = false, require = 0, cancellable = true, at = @At("HEAD"))
    private void mahouFamiliars$lessOften(CallbackInfo ci) {
        if (!((Object) this instanceof Entity self)) return;
        if (self.level().isClientSide || (self.tickCount & 1) != 0) ci.cancel();
    }
}
