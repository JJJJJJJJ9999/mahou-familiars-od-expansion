package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.GandrCrater;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gandr's impact also blasts a crater (see GandrCrater). Skipped quietly if Mahou Tsukai is missing or changes. */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.entity.mahoujin.GandrEntity", remap = false)
public abstract class GandrImpactMixin {
    @Inject(method = "onHit", at = @At("HEAD"), remap = false, require = 0)
    private void mahouFamiliars$crater(HitResult hit, CallbackInfo ci) {
        GandrCrater.beginHit(this); // damage floor for tough targets while the hit is dealt
        GandrCrater.onHit(this, hit);
    }

    @Inject(method = "onHit", at = @At("RETURN"), remap = false, require = 0)
    private void mahouFamiliars$hitDone(HitResult hit, CallbackInfo ci) {
        GandrCrater.endHit();
    }
}
