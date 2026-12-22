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
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Renders the left-behind body with its owner's skin (1.21.1 skin API). */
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
        this.model = skin(entity).model() == PlayerSkin.Model.SLIM ? slim : wide;
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(FamiliarBodyEntity entity) {
        return skin(entity).texture();
    }

    private static PlayerSkin skin(FamiliarBodyEntity entity) {
        UUID owner = entity.getOwnerId();
        if (owner == null) return DefaultPlayerSkin.get(UUID.randomUUID());
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(owner);
        return info != null ? info.getSkin() : DefaultPlayerSkin.get(owner);
    }
}
