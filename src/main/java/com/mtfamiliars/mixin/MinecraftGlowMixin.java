package com.mtfamiliars.mixin;

import com.mtfamiliars.od.ClientGlow;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client only: outlines your familiars and what your Mana Leak reveals (seen through walls, like the glowing effect). */
@Mixin(Minecraft.class)
public abstract class MinecraftGlowMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void mahouFamiliars$glow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (ClientGlow.colour(entity) >= 0) cir.setReturnValue(true);
    }
}
