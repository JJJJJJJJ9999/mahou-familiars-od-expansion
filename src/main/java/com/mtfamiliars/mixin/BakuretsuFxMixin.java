package com.mtfamiliars.mixin;

import com.mtfamiliars.client.od.ExplosionFx;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Staff of Explosive Od Condensation on 1.20.1: draws the blast like Mahou Tsukai 1.21.1 does (ExplosionFx) instead
 * of filling the area with vanilla explosion particles. If anything doesn't match, Mahou Tsukai's own effect runs.
 */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.item.spells.mystic.MysticStaff.Bakuretsu", remap = false)
public abstract class BakuretsuFxMixin {
    @Inject(method = "explosionB", remap = false, require = 0, cancellable = true, at = @At("HEAD"))
    private void mahouFamiliars$fx(Level level, Player player, CallbackInfo ci) {
        if (level == null || !level.isClientSide) return;
        try {
            Class<?> c = getClass();
            java.lang.reflect.Field fx = c.getDeclaredField("posX"), fy = c.getDeclaredField("posY"),
                    fz = c.getDeclaredField("posZ"), fr = c.getDeclaredField("radius");
            fx.setAccessible(true);
            fy.setAccessible(true);
            fz.setAccessible(true);
            fr.setAccessible(true);
            ExplosionFx.spawn(fx.getFloat(this), fy.getFloat(this), fz.getFloat(this), fr.getInt(this));
            ci.cancel();
        } catch (Throwable ignored) {
        }
    }
}
