package com.mtfamiliars.client;

import com.mtfamiliars.client.screen.FamiliarInventoryScreen;
import com.mtfamiliars.familiar.FamiliarAction;
import com.mtfamiliars.network.Network;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;

public final class ClientEvents {
    private ClientEvents() {}

    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, ClientEvents::onClientTick);
        bus.addListener(EventPriority.LOWEST, false, MovementInputUpdateEvent.class, ClientEvents::onMovementInput);
        bus.addListener(EventPriority.NORMAL, false, ViewportEvent.ComputeCameraAngles.class, ClientEvents::onCameraAngles);
        bus.addListener(EventPriority.HIGHEST, false, InputEvent.InteractionKeyMappingTriggered.class, ClientEvents::onInteraction);
        bus.addListener(EventPriority.NORMAL, false, RenderHandEvent.class, ClientEvents::onRenderHand);
        bus.addListener(EventPriority.HIGH, false, RenderLivingEvent.Pre.class, GhostRenderer::onRenderLivingPre);
        bus.addListener(EventPriority.NORMAL, false, net.minecraftforge.client.event.RenderGuiEvent.Post.class, ClientEvents::onRenderGui);
        bus.addListener(EventPriority.NORMAL, false, ScreenEvent.Opening.class, e -> CompendiumPatch.onScreenOpening(e.getNewScreen()));
        bus.addListener(EventPriority.NORMAL, false, InputEvent.InteractionKeyMappingTriggered.class, e -> {
            // Od Talisman: left-click loads the saved Od allocation (instead of hitting / mining).
            if (!e.isCanceled() && e.isAttack() && com.mtfamiliars.client.od.OdClient.talismanLeftClick()) {
                e.setCanceled(true);
                e.setSwingHand(true);
            }
        });
        bus.addListener(EventPriority.NORMAL, false, ScreenEvent.Init.Post.class, OdUi::onScreenInit);
        bus.addListener(EventPriority.NORMAL, false, ScreenEvent.Render.Pre.class, OdUi::onScreenRender);
        bus.addListener(EventPriority.HIGHEST, false, net.minecraftforge.client.event.RenderLevelStageEvent.class, e -> {
            if (e.getStage() == net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_SKY) {
                com.mtfamiliars.compat.MahouRenderPatch.circleFrameStart();
                com.mtfamiliars.client.MahouRenderCull.beginFrame(e.getFrustum());
            } else if (e.getStage() == net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                com.mtfamiliars.compat.MahouRenderPatch.flushCircles();
            }
        });
        bus.addListener(EventPriority.NORMAL, false, net.minecraftforge.client.event.RenderLevelStageEvent.class,
                com.mtfamiliars.client.od.LeakMarkers::render);
        bus.addListener(EventPriority.NORMAL, false, net.minecraftforge.client.event.RenderLevelStageEvent.class,
                com.mtfamiliars.client.od.LeakOverlay::render);
        bus.addListener(EventPriority.NORMAL, false, net.minecraftforge.client.event.RenderLevelStageEvent.class,
                com.mtfamiliars.client.od.OdColumn::render);
        bus.addListener(EventPriority.NORMAL, false, net.minecraftforge.client.event.RenderLevelStageEvent.class,
                com.mtfamiliars.client.od.ExplosionFx::render);
        bus.addListener(EventPriority.NORMAL, false, net.minecraftforge.client.event.RenderGuiEvent.Post.class, e -> {
            com.mtfamiliars.client.od.LeakMarkers.renderScreen(e.getGuiGraphics());
            OdUi.renderHud(e.getGuiGraphics());
        });
        bus.addListener(EventPriority.NORMAL, false, ClientPlayerNetworkEvent.LoggingOut.class, e -> {
            com.mtfamiliars.client.od.OdClient.reset();
            ClientPossession.stopLocal();
            ClientFamiliarData.reset();
            ClientGhosts.clear();
        });
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        while (Keybinds.OPEN_INVENTORY.consumeClick()) {
            if (mc.screen == null && !ClientPossession.active()) {
                Network.requestSync();
                mc.setScreen(new FamiliarInventoryScreen());
            }
        }
        while (Keybinds.SIGNAL_ATTACK.consumeClick()) {
            if (mc.screen == null) {
                // While experiencing a familiar, aim from its eyes (the others still get the order).
                Entity self = ClientPossession.active() ? ClientPossession.entity() : null;
                Entity from = self != null ? self : mc.player;
                Entity target = ClientPossession.pick(from, from.getEyePosition(), mc.player.getViewVector(1.0f), 64.0,
                        e -> e != mc.player && !(e instanceof com.mtfamiliars.entity.FamiliarBodyEntity) && !ClientGhosts.isGhost(e.getId()));
                // Looking at nothing: tell every familiar to stop attacking.
                Network.sendSignal(target != null ? target.getId() : -1);
            }
        }
        while (Keybinds.EXIT_EXPERIENCE.consumeClick()) {
            if (ClientPossession.active()) {
                Network.sendAction(FamiliarAction.STOP_EXPERIENCE, null);
                ClientPossession.stopLocal();
            }
        }
        while (Keybinds.OD_FLOW.consumeClick()) {
            if (mc.screen == null) com.mtfamiliars.client.od.OdClient.toggleFlow();
        }
        while (Keybinds.OD_SCREEN.consumeClick()) {
            if (mc.screen == null && !ClientPossession.active() && com.mtfamiliars.client.od.OdClient.serverEnabled) mc.setScreen(new com.mtfamiliars.client.od.OdFlowScreen());
        }
        while (Keybinds.OD_WHEEL.consumeClick()) {
            if (mc.screen == null && !ClientPossession.active()) mc.setScreen(new com.mtfamiliars.client.od.LeakWheelScreen());
        }
        com.mtfamiliars.client.od.ExplosionFx.tick();
        com.mtfamiliars.client.od.OdClient.tick(mc);
        ClientPossession.tick(mc);
        // Riding a (flying) familiar: send movement so the server can fly it.
        if (!ClientPossession.active() && mc.player.getVehicle() instanceof net.minecraft.world.entity.Mob) {
            net.minecraft.client.player.Input in = mc.player.input;
            Network.sendInput(in.forwardImpulse, in.leftImpulse, in.jumping, Keybinds.DESCEND.isDown(),
                    mc.player.getYRot(), mc.player.getXRot());
        }
    }

    private static void onMovementInput(MovementInputUpdateEvent event) {
        if (ClientPossession.active()) ClientPossession.captureInput(event.getInput());
    }

    private static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!ClientPossession.active()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float pt = (float) event.getPartialTick();
        event.setYaw(mc.player.getViewYRot(pt));
        event.setPitch(mc.player.getViewXRot(pt));
    }

    private static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!ClientPossession.active()) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.isAttack()) ClientPossession.attack();
    }

    /**
     * While experiencing, the real player is in spectator mode, which hides the vanilla crosshair most of the time;
     * draw a simple one so the familiar can still aim.
     */
    private static void onRenderGui(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientPossession.active() || mc.player == null || !mc.player.isSpectator() || mc.options.hideGui) return;
        net.minecraft.client.gui.GuiGraphics g = event.getGuiGraphics();
        int cx = g.guiWidth() / 2;
        int cy = g.guiHeight() / 2;
        int c = 0xE0FFFFFF;
        g.fill(cx - 4, cy, cx + 5, cy + 1, c);
        g.fill(cx, cy - 4, cx + 1, cy + 5, c);
    }

    private static void onRenderHand(RenderHandEvent event) {
        if (ClientPossession.active()) event.setCanceled(true);
    }
}
