package com.mtfamiliars.mixin;

import com.mtfamiliars.entity.FamiliarBodyEntity;
import com.mtfamiliars.familiar.FamiliarManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Mahou Tsukai asks {@code ContractMahoujinTileEntity.isImmuneToSpell(level, casterUUID, entity)} before its
 * boundaries (Drain Life, Displacement, Gravity, Alarm, ...) and other spells affect an entity. It already spares the
 * caster and the caster's tamed pets; this also spares:
 * <ul>
 *   <li>the caster's own familiars, and the familiars of players contracted with the caster;</li>
 *   <li>the stand-in body left behind during Familiar Magic: Experience, which counts as its owner (so the caster's
 *       body, and the bodies of players contracted with the caster, stay put).</li>
 * </ul>
 * Boundaries cast by other players are unaffected. If Mahou Tsukai changes, this injection is skipped instead of crashing.
 */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.tile.exchange.ContractMahoujinTileEntity", remap = false)
public abstract class ContractImmunityMixin {
    private static Method mahouFamiliars$isImmune;

    @Inject(method = "isImmuneToSpell", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void mahouFamiliars$spareOwnFamiliars(Level level, UUID caster, Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (caster == null || entity == null) return;
        if (FamiliarManager.isFamiliarOf(entity, caster)) {
            cir.setReturnValue(true);
            return;
        }
        // Familiars of players contracted with the caster are spared too.
        UUID familiarOwner = FamiliarManager.getOwner(entity);
        if (familiarOwner != null && com.mtfamiliars.compat.ContractCompat.areContracted(level, caster, familiarOwner)) {
            cir.setReturnValue(true);
            return;
        }
        if (entity instanceof FamiliarBodyEntity body) {
            UUID owner = body.getOwnerId();
            if (owner == null) return;
            if (owner.equals(caster)) {
                cir.setReturnValue(true);
                return;
            }
            // Same answer as for the owner themselves (e.g. contracted with the caster).
            Player player = level.getPlayerByUUID(owner);
            if (player == null) return;
            try {
                if (mahouFamiliars$isImmune == null) {
                    mahouFamiliars$isImmune = Class.forName("stepsword.mahoutsukai.tile.exchange.ContractMahoujinTileEntity")
                            .getMethod("isImmuneToSpell", Level.class, UUID.class, Entity.class);
                }
                if ((Boolean) mahouFamiliars$isImmune.invoke(null, level, caster, player)) cir.setReturnValue(true);
            } catch (Throwable ignored) {
            }
        }
    }
}
