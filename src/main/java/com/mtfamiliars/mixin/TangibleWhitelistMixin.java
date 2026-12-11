package com.mtfamiliars.mixin;

import com.mtfamiliars.familiar.FamiliarManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.UUID;

/**
 * A Tangible boundary's invisible walls let through the caster plus a whitelist (people they have contracts with),
 * which {@code TangibleBoundaryMahoujinTileEntity.getWhitelist()} builds and copies into every barrier block.
 * This adds the caster's active familiars to that whitelist so they walk through their own summoner's walls.
 */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.tile.boundary.TangibleBoundaryMahoujinTileEntity", remap = false)
public abstract class TangibleWhitelistMixin {
    private static Method mahouFamiliars$getCaster;

    @Inject(method = "getWhitelist", at = @At("RETURN"), remap = false, require = 0)
    private void mahouFamiliars$letFamiliarsThrough(CallbackInfoReturnable<HashSet<UUID>> cir) {
        HashSet<UUID> whitelist = cir.getReturnValue();
        if (whitelist == null) return;
        try {
            if (mahouFamiliars$getCaster == null) mahouFamiliars$getCaster = this.getClass().getMethod("getCasterUUID");
            Object caster = mahouFamiliars$getCaster.invoke(this);
            if (caster instanceof UUID owner) whitelist.addAll(FamiliarManager.familiarEntityIds(owner));
        } catch (Throwable ignored) {
        }
    }
}
