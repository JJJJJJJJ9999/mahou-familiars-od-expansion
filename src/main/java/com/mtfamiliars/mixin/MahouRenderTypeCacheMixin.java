package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.MahouRenderPatch;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mahou Tsukai makes a new render style, with a unique name, for every circle piece and rune ring it draws, every
 * frame. The number it's given only goes into that name, so one style per texture is reused (see MahouRenderPatch).
 */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.render.MahoujinRenderType", remap = false)
public abstract class MahouRenderTypeCacheMixin {
    private static final String MAHOUJIN = "createMahoujinRenderType(Lnet/minecraft/resources/ResourceLocation;IZ)Lnet/minecraft/client/renderer/RenderType;";
    private static final String RUNES = "createRunesRenderType(Lnet/minecraft/resources/ResourceLocation;I)Lnet/minecraft/client/renderer/RenderType;";
    private static final String RUNES_P = "createRunesPRenderType(Lnet/minecraft/resources/ResourceLocation;I)Lnet/minecraft/client/renderer/RenderType;";

    @Inject(method = MAHOUJIN, remap = false, require = 0, cancellable = true, at = @At("HEAD"))
    private static void mahouFamiliars$reuseMahoujin(ResourceLocation tex, int index, boolean flag, CallbackInfoReturnable<RenderType> cir) {
        RenderType t = MahouRenderPatch.cachedStyle("mahoujin", tex, flag);
        if (t != null) cir.setReturnValue(t);
    }

    @Inject(method = MAHOUJIN, remap = false, require = 0, at = @At("RETURN"))
    private static void mahouFamiliars$keepMahoujin(ResourceLocation tex, int index, boolean flag, CallbackInfoReturnable<RenderType> cir) {
        MahouRenderPatch.storeStyle("mahoujin", tex, flag, cir.getReturnValue());
    }

    @Inject(method = RUNES, remap = false, require = 0, cancellable = true, at = @At("HEAD"))
    private static void mahouFamiliars$reuseRunes(ResourceLocation tex, int index, CallbackInfoReturnable<RenderType> cir) {
        RenderType t = MahouRenderPatch.cachedStyle("runes", tex, false);
        if (t != null) cir.setReturnValue(t);
    }

    @Inject(method = RUNES, remap = false, require = 0, at = @At("RETURN"))
    private static void mahouFamiliars$keepRunes(ResourceLocation tex, int index, CallbackInfoReturnable<RenderType> cir) {
        MahouRenderPatch.storeStyle("runes", tex, false, cir.getReturnValue());
    }

    @Inject(method = RUNES_P, remap = false, require = 0, cancellable = true, at = @At("HEAD"))
    private static void mahouFamiliars$reuseRunesP(ResourceLocation tex, int index, CallbackInfoReturnable<RenderType> cir) {
        RenderType t = MahouRenderPatch.cachedStyle("runesP", tex, false);
        if (t != null) cir.setReturnValue(t);
    }

    @Inject(method = RUNES_P, remap = false, require = 0, at = @At("RETURN"))
    private static void mahouFamiliars$keepRunesP(ResourceLocation tex, int index, CallbackInfoReturnable<RenderType> cir) {
        MahouRenderPatch.storeStyle("runesP", tex, false, cir.getReturnValue());
    }
}
