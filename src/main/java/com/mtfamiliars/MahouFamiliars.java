package com.mtfamiliars;

import com.mojang.logging.LogUtils;
import com.mtfamiliars.client.ClientSetup;
import com.mtfamiliars.familiar.FamiliarEvents;
import com.mtfamiliars.network.Network;
import com.mtfamiliars.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

/**
 * Mahou Tsukai: Familiars (Forge 1.20.1)
 */
@Mod(MahouFamiliars.MODID)
public class MahouFamiliars {
    public static final String MODID = "mahou_familiars";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MahouFamiliars() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModItems.ITEMS.register(modBus);
        com.mtfamiliars.registry.ModBlocks.BLOCKS.register(modBus);
        com.mtfamiliars.registry.ModBlocks.BLOCK_ENTITIES.register(modBus);
        com.mtfamiliars.registry.ModEntities.ENTITY_TYPES.register(modBus);
        modBus.addListener(com.mtfamiliars.registry.ModEntities::registerAttributes);
        modBus.addListener(this::buildTabs);

        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, Config.SPEC);

        Network.register();
        FamiliarEvents.register(MinecraftForge.EVENT_BUS);
        com.mtfamiliars.od.OdEvents.register(MinecraftForge.EVENT_BUS);
        com.mtfamiliars.compat.OdAttributes.raiseCaps();

        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientSetup.init(modBus);
        }
    }

    private void buildTabs(BuildCreativeModeTabContentsEvent event) {
        // Listed in Mahou Tsukai's own creative tab, next to its other scrolls.
        if (event.getTabKey().location().equals(new ResourceLocation("mahoutsukai", "mahoutsukai_tab"))) {
            event.accept(ModItems.FAMILIARISE_SCROLL.get());
            event.accept(ModItems.SPAWN_SCROLL.get());
            event.accept(ModItems.OD_TALISMAN.get());
        }
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }
}
