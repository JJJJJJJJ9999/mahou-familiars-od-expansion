package com.mtfamiliars.registry;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.block.SpawnCircleBlock;
import com.mtfamiliars.block.SpawnCircleBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MahouFamiliars.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MahouFamiliars.MODID);

    /** The active Spawn boundary circle (made with a Spawn Scroll or the blood circle ritual). */
    public static final RegistryObject<Block> SPAWN_CIRCLE = BLOCKS.register("spawn_circle",
            () -> new SpawnCircleBlock(BlockBehaviour.Properties.of().noCollission().noOcclusion().strength(0.5f)
                    .sound(SoundType.WOOL).pushReaction(PushReaction.DESTROY).lightLevel(s -> 4)));

    public static final RegistryObject<BlockEntityType<SpawnCircleBlockEntity>> SPAWN_CIRCLE_ENTITY = BLOCK_ENTITIES.register("spawn_circle",
            () -> BlockEntityType.Builder.of(SpawnCircleBlockEntity::new, SPAWN_CIRCLE.get()).build(null));

    private ModBlocks() {}
}
