package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.familiar.FamiliarManager;
import com.mtfamiliars.familiar.FamiliarRecord;
import com.mtfamiliars.familiar.FamiliarSavedData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Resolved state of a summoned familiar, looked up by its goals. */
public record FamiliarContext(Mob mob, FamiliarRecord record, UUID ownerId, @Nullable ServerPlayer owner, boolean possessed) {

    @Nullable
    public static FamiliarContext of(Mob mob) {
        if (mob.level().isClientSide) return null;
        UUID ownerId = FamiliarManager.getOwner(mob);
        UUID recordId = FamiliarManager.getRecordId(mob);
        if (ownerId == null || recordId == null) return null;
        MinecraftServer server = mob.getServer();
        if (server == null) return null;
        FamiliarRecord r = FamiliarSavedData.get(server).find(ownerId, recordId);
        if (r == null || !r.onField || !mob.getUUID().equals(r.activeEntity)) return null;
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        return new FamiliarContext(mob, r, ownerId, owner, FamiliarManager.getPossession(mob.getUUID()) != null);
    }

    public boolean ownerNearby() {
        return owner != null && owner.isAlive() && !owner.isSpectator() && owner.level() == mob.level();
    }
}
