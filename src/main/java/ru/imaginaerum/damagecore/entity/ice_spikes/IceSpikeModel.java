package ru.imaginaerum.damagecore.entity.ice_spikes;

import net.minecraft.resources.ResourceLocation;
import ru.imaginaerum.damagecore.Damagecore_1_21_1_neo;
import software.bernie.geckolib.model.GeoModel;

public class IceSpikeModel extends GeoModel<IceSpikeEntity> {
    private static final ResourceLocation[] MODELS = {
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "geo/ice_spike_1.geo.json"),
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "geo/ice_spike_2.geo.json")
    };
    private static final ResourceLocation[] TEXTURES = {
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "textures/entity/ice_spike_1.png"),
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "textures/entity/ice_spike_2.png")
    };
    private static final ResourceLocation ANIMATION =
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "animations/entity/ice_spike.animation.json");

    @Override
    public ResourceLocation getModelResource(IceSpikeEntity animatable) {
        return MODELS[Math.abs(animatable.getModelVariant()) % MODELS.length];
    }
    @Override
    public ResourceLocation getTextureResource(IceSpikeEntity animatable) {
        return TEXTURES[Math.abs(animatable.getModelVariant()) % TEXTURES.length];
    }
    @Override
    public ResourceLocation getAnimationResource(IceSpikeEntity animatable) {
        return ANIMATION;
    }
}