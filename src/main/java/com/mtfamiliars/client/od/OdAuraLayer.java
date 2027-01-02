package com.mtfamiliars.client.od;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mtfamiliars.od.OdAllocation;
import com.mtfamiliars.od.OdPart;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The Od armour: an energy shell in the player's aura colour (a neutral swirl texture, so the tint is exactly the chosen colour) over every body part with at least 10% of the
 * player's Od, shown while Od flow is on and the player isn't hiding it ("No Leakage"). One extra model pass, the
 * same cost as a piece of armour.
 */
public class OdAuraLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation SWIRL = new ResourceLocation("mahou_familiars", "textures/entity/od_swirl.png");
    private final HumanoidModel<AbstractClientPlayer> model;

    public OdAuraLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent, EntityModelSet models) {
        super(parent);
        this.model = new HumanoidModel<>(models.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                       float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        OdClient.Visual v = OdClient.auraFor(player);
        if (v == null || player.isInvisible()) return;
        OdAllocation a = v.alloc();
        getParentModel().copyPropertiesTo(model);
        model.setAllVisible(false);
        model.head.visible = model.hat.visible = a.get(OdPart.HEAD) >= 10;
        model.body.visible = a.get(OdPart.TORSO) >= 10;
        model.leftArm.visible = model.rightArm.visible = a.get(OdPart.ARMS) >= 10;
        model.leftLeg.visible = model.rightLeg.visible = a.get(OdPart.LEGS) >= 10;
        float t = (player.tickCount + partialTick) * 0.01f;
        // Dark colours: a see-through dark shell underneath (glow alone can't make anything darker), up to pitch
        // black. Then the glow in your colour on top.
        int shade = shadeAlpha(v.colour(), v.opacity(), 0.9f);
        if (shade > 4) {
            VertexConsumer dark = buffers.getBuffer(RenderType.entityTranslucentEmissive(SWIRL));
            model.renderToBuffer(pose, dark, light, OverlayTexture.NO_OVERLAY, 0f, 0f, 0f, shade / 255f);
        }
        VertexConsumer vc = buffers.getBuffer(RenderType.energySwirl(SWIRL, t % 1.0f, t % 1.0f));
        int c = scaled(v.colour(), v.opacity()); // the shell glows additively: opacity dims it
        model.renderToBuffer(pose, vc, light, OverlayTexture.NO_OVERLAY, ((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f, 1.0f);
    }

    /**
     * How strongly to darken for this colour (0..255): nothing for bright colours, the most for black, times the
     * opacity and {@code max}.
     */
    static int shadeAlpha(int c, float opacity, float max) {
        int v = Math.max((c >> 16) & 255, Math.max((c >> 8) & 255, c & 255));
        float dark = 1f - v / 255f;
        return Math.round(dark * dark * opacity * max * 255f);
    }

    /** Scales a colour towards black (for additive glows, that's how see-through they look). */
    static int scaled(int c, float k) {
        int r = (int) (((c >> 16) & 255) * k), g = (int) (((c >> 8) & 255) * k), b = (int) ((c & 255) * k);
        return r << 16 | g << 8 | b;
    }
}
