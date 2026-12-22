package com.mtfamiliars.client;

import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;

public final class ClientSetup {
    private ClientSetup() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(ClientSetup::registerKeys);
        modBus.addListener(ClientSetup::registerRenderers);
        modBus.addListener(ClientSetup::addLayers);
        // Rename Mahou Tsukai's "mana" to "Od" after every language (re)load.
        modBus.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, net.minecraftforge.client.event.RegisterClientReloadListenersEvent.class, e ->
                e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) rm ->
                        com.mtfamiliars.client.od.OdLanguage.install()));
        ClientEvents.register(MinecraftForge.EVENT_BUS);
        com.mtfamiliars.client.od.OdClient.init();
    }

    /** The mana armour aura on every player model. */
    private static void addLayers(net.minecraftforge.client.event.EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer) {
                renderer.addLayer(new com.mtfamiliars.client.od.OdAuraLayer(renderer, event.getEntityModels()));
            }
        }
    }

    private static void registerRenderers(net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(com.mtfamiliars.registry.ModEntities.BODY.get(), FamiliarBodyRenderer::new);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(Keybinds.OPEN_INVENTORY);
        event.register(Keybinds.SIGNAL_ATTACK);
        event.register(Keybinds.EXIT_EXPERIENCE);
        event.register(Keybinds.DESCEND);
        event.register(Keybinds.OD_FLOW);
        event.register(Keybinds.OD_SCREEN);
        event.register(Keybinds.OD_WHEEL);
    }
}
