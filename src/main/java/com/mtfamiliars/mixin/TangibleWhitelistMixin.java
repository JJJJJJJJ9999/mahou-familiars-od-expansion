package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.ContractCompat;
import com.mtfamiliars.familiar.FamiliarManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.UUID;

/**
 * Who may pass through a Tangible Boundary is the whitelist that
 * {@code TangibleBoundaryMahoujinTileEntity.getWhitelist()} builds and copies into every barrier block. Mahou Tsukai
 * only reads the caster's contracts one way round, so some contracted players got blocked. This adds:
 * <ul>
 *   <li>every player contracted with the caster, whichever way the contract was stored;</li>
 *   <li>the caster's familiars, and the familiars of every contracted player.</li>
 * </ul>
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
            if (!(caster instanceof UUID owner)) return;
            whitelist.addAll(FamiliarManager.familiarEntityIds(owner));
            Level level = ((Object) this) instanceof BlockEntity be ? be.getLevel() : null;
            if (level == null) return;
            for (UUID friend : ContractCompat.contractedWith(level, owner)) {
                whitelist.add(friend);
                whitelist.addAll(FamiliarManager.familiarEntityIds(friend));
            }
        } catch (Throwable ignored) {
        }
    }
}
