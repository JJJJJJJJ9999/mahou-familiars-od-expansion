package com.mtfamiliars.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mtfamiliars.compat.MahouRenderPatch;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.world.entity.Entity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Faster Mystic Eyes of Leyline Perception rendering (see MahouRenderPatch). */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.render.overlay.RenderLeyLines", remap = false)
public abstract class LeylineRenderMixin {
    /** After Mahou Tsukai's own checks (leyline dimension, Mystic Eyes active): the cached, batched loop. */
    @Inject(method = "leyRender", remap = false, require = 0, cancellable = true, at = @At(value = "FIELD",
            target = "Lstepsword/mahoutsukai/render/overlay/RenderLeyLines;indexcounter:I", opcode = Opcodes.PUTSTATIC,
            shift = At.Shift.AFTER))
    private static void mahouFamiliars$cachedLoop(Entity viewer, PoseStack stack, float partialTick, CallbackInfo ci) {
        if (MahouRenderPatch.leylines(viewer, stack, partialTick)) ci.cancel();
    }

    @Inject(method = "leyRender", remap = false, require = 0, at = @At("RETURN"))
    private static void mahouFamiliars$flush(Entity viewer, PoseStack stack, float partialTick, CallbackInfo ci) {
        MahouRenderPatch.flush();
    }

    @Redirect(method = "doRender", remap = false, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderBuffers;bufferSource()Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"))
    private static MultiBufferSource.BufferSource mahouFamiliars$batch(RenderBuffers buffers) {
        return MahouRenderPatch.source(buffers.bufferSource());
    }
}
