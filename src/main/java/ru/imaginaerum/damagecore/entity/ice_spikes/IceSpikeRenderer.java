package ru.imaginaerum.damagecore.entity.ice_spikes;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class IceSpikeRenderer extends GeoEntityRenderer<IceSpikeEntity> {
    public IceSpikeRenderer(EntityRendererProvider.Context context) {
        super(context, new IceSpikeModel());
    }

    @Override
    protected void applyRotations(IceSpikeEntity animatable, PoseStack poseStack,
                                  float ageInTicks, float rotationYaw,
                                  float partialTick, float nativeScale) {
        super.applyRotations(animatable, poseStack, ageInTicks, rotationYaw, partialTick, nativeScale);
        // Дополнительный наклон вбок до 45 градусов
        float angle = animatable.getSpikeAngle();
        poseStack.mulPose(Axis.XP.rotationDegrees(angle));
    }
}