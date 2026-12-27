package com.mtfamiliars.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mtfamiliars.entity.FamiliarBodyEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Renders the left-behind body with its owner's skin (1.20.1 skin API). */
public class FamiliarBodyRenderer extends LivingEntityRenderer<FamiliarBodyEntity, PlayerModel<FamiliarBodyEntity>> {
    private final PlayerModel<FamiliarBodyEntity> wide;
    private final PlayerModel<FamiliarBodyEntity> slim;

    public FamiliarBodyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        wide = this.model;
        slim = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    @Override
    public void render(FamiliarBodyEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        this.model = isSlim(entity) ? slim : wide;
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(FamiliarBodyEntity entity) {
        UUID owner = entity.getOwnerId();
        if (owner == null) return DefaultPlayerSkin.getDefaultSkin();
        PlayerInfo info = info(owner);
        return info != null ? info.getSkinLocation() : DefaultPlayerSkin.getDefaultSkin(owner);
    }

    private static boolean isSlim(FamiliarBodyEntity entity) {
        UUID owner = entity.getOwnerId();
        if (owner == null) return false;
        PlayerInfo info = info(owner);
        String model = info != null ? info.getModelName() : DefaultPlayerSkin.getSkinModelName(owner);
        return "slim".equals(model);
    }

    private static PlayerInfo info(UUID owner) {
        var connection = Minecraft.getInstance().getConnection();
        return connection == null ? null : connection.getPlayerInfo(owner);
    }
}
