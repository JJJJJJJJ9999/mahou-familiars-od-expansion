package com.mtfamiliars.mixin;

import com.mtfamiliars.familiar.FamiliarManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Mahou Tsukai asks {@code ContractMahoujinTileEntity.isImmuneToSpell(level, casterUUID, entity)} before its
 * boundaries (Drain Life, Displacement, Gravity, Alarm, ...) and other spells affect an entity. It already spares the
 * caster and the caster's tamed pets; this makes the caster's own familiars immune as well. Boundaries cast by other
 * players are unaffected. If Mahou Tsukai changes, this injection is skipped instead of crashing.
 */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.tile.exchange.ContractMahoujinTileEntity", remap = false)
public abstract class ContractImmunityMixin {
    @Inject(method = "isImmuneToSpell", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void mahouFamiliars$spareOwnFamiliars(Level level, UUID caster, Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (caster != null && entity != null && FamiliarManager.isFamiliarOf(entity, caster)) {
            cir.setReturnValue(true);
        }
    }
}
