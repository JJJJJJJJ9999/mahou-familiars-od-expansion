package com.mtfamiliars.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.util.FastColor;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * Draws familiar ghosts as a pale, translucent, gently floating copy of the creature's model
 * (instead of the normal model, armour and held items).
 */
public final class GhostRenderer {
    private GhostRenderer() {}

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void onRenderLivingPre(RenderLivingEvent.Pre event) {
        LivingEntity e = event.getEntity();
        if (!ClientGhosts.isGhost(e.getId())) return;
        event.setCanceled(true);

        LivingEntityRenderer renderer = event.getRenderer();
        EntityModel model = renderer.getModel();
        float pt = event.getPartialTick();
        PoseStack pose = event.getPoseStack();

        pose.pushPose();
        float bodyRot = Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot);
        float headRot = Mth.rotLerp(pt, e.yHeadRotO, e.yHeadRot);
        float pitch = Mth.lerp(pt, e.xRotO, e.getXRot());
        float bob = Mth.sin((e.tickCount + pt) * 0.08f) * 0.08f;
        pose.translate(0.0f, 0.15f + bob, 0.0f);
        pose.mulPose(Axis.YP.rotationDegrees(180.0f - bodyRot));
        pose.scale(-1.0f, -1.0f, 1.0f);
        pose.translate(0.0f, -1.501f, 0.0f);

        model.young = e.isBaby();
        model.riding = false;
        model.attackTime = 0.0f;
        model.prepareMobModel(e, 0.0f, 0.0f, pt);
        model.setupAnim(e, 0.0f, 0.0f, e.tickCount + pt, headRot - bodyRot, pitch);

        ResourceLocation texture = renderer.getTextureLocation(e);
        VertexConsumer vc = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(texture));
        model.renderToBuffer(pose, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, FastColor.ARGB32.color(115, 166, 217, 255));
        pose.popPose();
    }
}
