package com.mtfamiliars.registry;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.item.FamiliarParchmentItem;
import com.mtfamiliars.item.FamiliariseScrollItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MahouFamiliars.MODID);

    public static final RegistryObject<Item> FAMILIARISE_SCROLL = ITEMS.register("familiarise_scroll",
            () -> new FamiliariseScrollItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON)));

    /** Only used as the icon of a familiar inside the familiar inventory. Not obtainable. */
    public static final RegistryObject<Item> FAMILIAR_PARCHMENT = ITEMS.register("familiar_parchment",
            () -> new FamiliarParchmentItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    /** Saves and loads Od flow allocations. */
    public static final RegistryObject<Item> OD_TALISMAN = ITEMS.register("od_talisman",
            () -> new com.mtfamiliars.item.OdTalismanItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    /** Boundary scroll: right-click the top of a block to draw an active Spawn circle there. */
    public static final RegistryObject<Item> SPAWN_SCROLL = ITEMS.register("spawn_scroll",
            () -> new com.mtfamiliars.item.SpawnScrollItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON)));

    private ModItems() {}
}
