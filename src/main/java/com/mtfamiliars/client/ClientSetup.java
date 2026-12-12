package com.mtfamiliars.client;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class ClientSetup {
    private ClientSetup() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(ClientSetup::registerKeys);
        modBus.addListener(ClientSetup::registerRenderers);
        modBus.addListener(ClientSetup::addLayers);
        // Rename Mahou Tsukai's "mana" to "Od" after every language (re)load.
        modBus.addListener(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent.class, e ->
                e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) rm ->
                        com.mtfamiliars.client.od.OdLanguage.install()));
        ClientEvents.register(NeoForge.EVENT_BUS);
        com.mtfamiliars.client.od.OdClient.init();
    }

    /** The Od armour aura on every player model. */
    private static void addLayers(net.neoforged.neoforge.client.event.EntityRenderersEvent.AddLayers event) {
        for (net.minecraft.client.resources.PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer) {
                renderer.addLayer(new com.mtfamiliars.client.od.OdAuraLayer(renderer, event.getEntityModels()));
            }
        }
    }

    private static void registerRenderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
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
