package com.mtfamiliars;

import com.mojang.logging.LogUtils;
import com.mtfamiliars.client.ClientSetup;
import com.mtfamiliars.familiar.FamiliarEvents;
import com.mtfamiliars.network.Network;
import com.mtfamiliars.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;

/**
 * Mahou Tsukai: Familiars (NeoForge 1.21.1)
 */
@Mod(MahouFamiliars.MODID)
public class MahouFamiliars {
    public static final String MODID = "mahou_familiars";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MahouFamiliars(IEventBus modBus, ModContainer container) {
        ModItems.ITEMS.register(modBus);
        com.mtfamiliars.registry.ModBlocks.BLOCKS.register(modBus);
        com.mtfamiliars.registry.ModBlocks.BLOCK_ENTITIES.register(modBus);
        com.mtfamiliars.registry.ModEntities.ENTITY_TYPES.register(modBus);
        modBus.addListener(com.mtfamiliars.registry.ModEntities::registerAttributes);
        modBus.addListener(this::buildTabs);
        modBus.addListener(Network::register);

        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);

        FamiliarEvents.register(NeoForge.EVENT_BUS);
        com.mtfamiliars.od.OdEvents.register(NeoForge.EVENT_BUS);
        com.mtfamiliars.compat.OdAttributes.raiseCaps();

        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientSetup.init(modBus);
        }
    }

    private void buildTabs(BuildCreativeModeTabContentsEvent event) {
        // Listed in Mahou Tsukai's own creative tab, next to its other scrolls.
        if (event.getTabKey().location().equals(ResourceLocation.fromNamespaceAndPath("mahoutsukai", "mahoutsukai_tab"))) {
            event.accept(ModItems.FAMILIARISE_SCROLL.get());
            event.accept(ModItems.SPAWN_SCROLL.get());
            event.accept(ModItems.OD_TALISMAN.get());
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
