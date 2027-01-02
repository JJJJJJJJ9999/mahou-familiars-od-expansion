package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.MaxMahouRate;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** /maxmahourate: while a rate is set, spending mahou grows max mahou at exactly that rate. */
@Pseudo
@Mixin(targets = {"stepsword.mahoutsukai.capability.mahou.PlayerManaManager", "stepsword.mahoutsukai.mana.PlayerManaManager"}, remap = false)
public abstract class MaxMahouRateMixin {
    @Inject(method = "updateManaCounter", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void mahouFamiliars$fixedRate(ServerPlayer player, int spent, CallbackInfo ci) {
        if (MaxMahouRate.onSpent(player, spent)) ci.cancel();
    }
}
