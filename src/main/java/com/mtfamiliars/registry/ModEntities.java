package com.mtfamiliars.registry;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.entity.FamiliarBodyEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, MahouFamiliars.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<FamiliarBodyEntity>> BODY = ENTITY_TYPES.register("projected_body",
            () -> EntityType.Builder.<FamiliarBodyEntity>of(FamiliarBodyEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .clientTrackingRange(10)
                    .build("projected_body"));

    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(BODY.get(), LivingEntity.createLivingAttributes().build());
    }

    private ModEntities() {}
}
