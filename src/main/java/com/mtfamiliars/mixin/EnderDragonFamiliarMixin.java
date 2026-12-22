package com.mtfamiliars.mixin;

import com.mtfamiliars.familiar.ai.BossController;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.DragonPhaseInstance;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Ender Dragon familiars keep their AI switched on (so the client animates and moves them), but:
 * <ul>
 *   <li>vanilla's own flight is skipped: the familiar controller, your riding or Experience moves it instead;</li>
 *   <li>its wings and head only hit what it's fighting (never you, your familiars or its rider);</li>
 *   <li>it doesn't smash through blocks.</li>
 * </ul>
 */
@Mixin(EnderDragon.class)
public abstract class EnderDragonFamiliarMixin {
    @Redirect(method = "aiStep", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/boss/enderdragon/phases/DragonPhaseInstance;getFlyTargetLocation()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 mahouFamiliars$noVanillaFlight(DragonPhaseInstance phase) {
        if (BossController.isFamiliarDragon((EnderDragon) (Object) this)) return null;
        return phase.getFlyTargetLocation();
    }

    @Inject(method = "knockBack(Ljava/util/List;)V", at = @At("HEAD"), require = 0)
    private void mahouFamiliars$wings(List<Entity> entities, CallbackInfo ci) {
        BossController.filterDragonVictims((EnderDragon) (Object) this, entities);
    }

    @Inject(method = "hurt(Ljava/util/List;)V", at = @At("HEAD"), require = 0)
    private void mahouFamiliars$head(List<Entity> entities, CallbackInfo ci) {
        BossController.filterDragonVictims((EnderDragon) (Object) this, entities);
    }

    @Inject(method = "checkWalls", at = @At("HEAD"), cancellable = true, require = 0)
    private void mahouFamiliars$noGriefing(AABB box, CallbackInfoReturnable<Boolean> cir) {
        if (BossController.isFamiliarDragon((EnderDragon) (Object) this)) cir.setReturnValue(false);
    }
}
