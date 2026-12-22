package com.mtfamiliars.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caps Mahou Tsukai's Gandr at 100 damage. Gandr deals max mahou x factor (0.01 by default), so with the default
 * config it stops growing at 10,000 max mahou. If Mahou Tsukai changes, the injection is skipped instead of crashing.
 */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.item.spells.secret.GandrSpellScroll", remap = false)
public abstract class GandrDamageCapMixin {
    private static final double MAX_GANDR_DAMAGE = 100.0;

    @Inject(method = "getDamage", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void mahouFamiliars$capGandr(CallbackInfoReturnable<Double> cir) {
        Double v = cir.getReturnValue();
        if (v != null && v > MAX_GANDR_DAMAGE) cir.setReturnValue(MAX_GANDR_DAMAGE);
    }
}
