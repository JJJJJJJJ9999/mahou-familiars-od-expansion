package com.mtfamiliars.mixin;

import com.mtfamiliars.compat.BakuretsuShare;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Staff of Explosive Od Condensation: everyone nearby sees the explosion effect (see BakuretsuShare). */
@Pseudo
@Mixin(targets = "stepsword.mahoutsukai.entity.mahoujin.MysticStaffMahoujinEntity", remap = false)
public abstract class BakuretsuShareMysticStaffMahoujinEntityMixin {
    @Redirect(method = "tick", remap = false, require = 0, at = @At(value = "INVOKE",
            target = "Lstepsword/mahoutsukai/networking/PacketHandler;sendTo(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"))
    private void mahouFamiliars$shareExplosion(ServerPlayer target, CustomPacketPayload packet) {
        BakuretsuShare.send(target, packet);
    }
}
