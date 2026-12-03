package ru.imaginaerum.damagecore.entity.ice_spikes;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

public class IceSpikeEntity extends Entity implements GeoEntity {
    private static final EntityDataAccessor<Integer> MODEL_VARIANT =
            SynchedEntityData.defineId(IceSpikeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SPIKE_ANGLE =
            SynchedEntityData.defineId(IceSpikeEntity.class, EntityDataSerializers.FLOAT);

    // Анимация: подъём → пауза → уход вниз
    private static final RawAnimation RISE_AND_FALL = RawAnimation.begin()
            .thenPlay("up")
            .thenWait(70)
            .thenPlay("fall");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public IceSpikeEntity(EntityType<? extends IceSpikeEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setInvulnerable(true);
    }

    /** Вызывать сразу после спавна. variant: 0-3, angleDeg: -45..45 */
    public void setupSpike(int variant, float angleDeg) {
        this.entityData.set(MODEL_VARIANT, variant);
        this.entityData.set(SPIKE_ANGLE, angleDeg);
    }

    public int getModelVariant() { return this.entityData.get(MODEL_VARIANT); }
    public float getSpikeAngle() { return this.entityData.get(SPIKE_ANGLE); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(MODEL_VARIANT, 0);
        builder.define(SPIKE_ANGLE, 0.0f);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "spike_controller", 0,
                state -> state.setAndContinue(RISE_AND_FALL)
        ).setAnimationSpeed(1.2f));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public void tick() {
        super.tick();
        // Автоудаление через 60 тиков (3 сек), чтобы не копились невидимые сущности
        if (!this.level().isClientSide && this.tickCount > 60) {
            this.discard();
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        this.entityData.set(MODEL_VARIANT, compound.getInt("Variant"));
        this.entityData.set(SPIKE_ANGLE, compound.getFloat("Angle"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        compound.putInt("Variant", getModelVariant());
        compound.putFloat("Angle", getSpikeAngle());
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
}