package ru.imaginaerum.damagecore.entity;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import ru.imaginaerum.damagecore.entity.chest_of_wild_currents.SunkenBarrelEntity;
import ru.imaginaerum.damagecore.entity.chest_of_wild_currents.SunkenBottleEntity;
import ru.imaginaerum.damagecore.entity.chest_of_wild_currents.ChestOfWildCurrentsEntity;
import ru.imaginaerum.damagecore.entity.ice_spikes.IceSpikeEntity;

import static ru.imaginaerum.damagecore.Damagecore_1_21_1_neo.MODID;

public class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<ChestOfWildCurrentsEntity>> CHEST_OF_WILD_CURRENTS =
            ENTITY_TYPES.register("chest_of_wild_currents", () ->
                    EntityType.Builder.<ChestOfWildCurrentsEntity>of(ChestOfWildCurrentsEntity::new, MobCategory.MISC)
                            .sized(1.0f, 0.9f)
                            .clientTrackingRange(10)
                            .updateInterval(1)
                            .build("chest_of_wild_currents"));
    public static final DeferredHolder<EntityType<?>, EntityType<SunkenBottleEntity>> SUNKEN_BOTTLE =
            ENTITY_TYPES.register("sunken_bottle", () ->
                    EntityType.Builder.<SunkenBottleEntity>of(SunkenBottleEntity::new, MobCategory.MISC)
                            .sized(0.5f, 0.9f)
                            .clientTrackingRange(10)
                            .updateInterval(1)
                            .build("sunken_bottle"));
    public static final DeferredHolder<EntityType<?>, EntityType<SunkenBarrelEntity>> SUNKEN_BARREL =
            ENTITY_TYPES.register("sunken_barrel", () ->
                    EntityType.Builder.<SunkenBarrelEntity>of(SunkenBarrelEntity::new, MobCategory.MISC)
                            .sized(0.9f, 0.9f)
                            .clientTrackingRange(10)
                            .updateInterval(2)
                            .build("sunken_barrel"));

    public static final DeferredHolder<EntityType<?>, EntityType<IceSpikeEntity>> ICE_SPIKE = ENTITY_TYPES.register("ice_spike",
            () -> EntityType.Builder.<IceSpikeEntity>of(IceSpikeEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.8f) // Размер хитбокса (можно сделать 0, так как isPickable false)
                    .clientTrackingRange(10)
                    .build("ice_spike")
    );
}