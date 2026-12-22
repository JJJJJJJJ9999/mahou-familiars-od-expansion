package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.MahouRenderPatch;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rho Aias draws its petals and rings together instead of one draw each (see MahouRenderPatch). */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.render.entity.RenderRhoAiasMahoujinEntity", remap = false)
public abstract class RhoAiasRenderMixin {
    @Redirect(method = "renderRhoAias", remap = false, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderBuffers;bufferSource()Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"))
    private static MultiBufferSource.BufferSource mahouFamiliars$batch(RenderBuffers buffers) {
        return MahouRenderPatch.source(buffers.bufferSource());
    }

    @Inject(method = "renderRhoAias", remap = false, require = 0, at = @At("RETURN"))
    private static void mahouFamiliars$flush(CallbackInfo ci) {
        MahouRenderPatch.flush();
    }
}
