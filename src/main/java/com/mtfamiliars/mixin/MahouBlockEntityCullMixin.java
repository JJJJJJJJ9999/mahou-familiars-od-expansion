package com.mtfamiliars.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mtfamiliars.client.MahouRenderCull;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips Mahou Tsukai blood circles out of view and idle Tangible Boundary wall blocks (see MahouRenderCull). */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class MahouBlockEntityCullMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void mahouFamiliars$cull(BlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (MahouRenderCull.skip(be)) ci.cancel();
    }
}
