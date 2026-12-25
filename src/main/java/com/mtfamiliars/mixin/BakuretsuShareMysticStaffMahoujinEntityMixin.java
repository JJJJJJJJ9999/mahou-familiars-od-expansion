package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.BakuretsuShare;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Staff of Explosive Od Condensation: everyone nearby sees the explosion effect (see BakuretsuShare). */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.entity.mahoujin.MysticStaffMahoujinEntity", remap = false)
public abstract class BakuretsuShareMysticStaffMahoujinEntityMixin {
    @Redirect(method = "m_8119_", remap = false, require = 0, at = @At(value = "INVOKE",
            target = "Lstepsword/mahoutsukai/networking/PacketHandler;sendTo(Lnet/minecraft/server/level/ServerPlayer;Ljava/lang/Object;)V"))
    private void mahouFamiliars$shareExplosion(ServerPlayer target, Object packet) {
        BakuretsuShare.send(target, packet);
    }
}
