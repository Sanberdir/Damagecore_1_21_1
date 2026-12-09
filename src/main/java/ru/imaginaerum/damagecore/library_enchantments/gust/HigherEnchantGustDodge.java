package ru.imaginaerum.damagecore.library_enchantments.gust;

import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.Animation;
import com.zigythebird.playeranimcore.animation.RawAnimation;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import com.zigythebird.playeranimcore.bones.AdvancedPlayerAnimBone;
import com.zigythebird.playeranimcore.easing.EasingType;
import com.zigythebird.playeranimcore.enums.PlayState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import ru.imaginaerum.damagecore.Damagecore_1_21_1_neo;
import ru.imaginaerum.damagecore.hud.elements.ManaBarElement;
import ru.imaginaerum.damagecore.library_damage.DamageContext;
import ru.imaginaerum.damagecore.library_damage.DamageType;
import ru.imaginaerum.damagecore.library_damage.ModDamageTypes;
import ru.imaginaerum.damagecore.library_damage.TypedDamageSource;
import ru.imaginaerum.damagecore.library_enchantments.HigherEnchant;
import ru.imaginaerum.damagecore.library_enchantments.HigherEnchants;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class HigherEnchantGustDodge {

    public static final ResourceLocation LAYER_ID =
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "gust_dodge");
    public static final ResourceLocation DODGE_ANIMATION =
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "gust_dodge");
    /** Фаза 2 — подготовка после прыжка назад. */
    public static final ResourceLocation CHARGE_ANIMATION =
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "gust_preparation_strike");
    /** Фаза 3 — удар с рывком вперёд. */
    public static final ResourceLocation SLASH_ANIMATION =
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "gust_strike");

    // ---- Тайминги (в тиках) ----
    /** Длительность фазы 1 (dodge) по умолчанию, если ресурс не найден. */
    public static final float DODGE_FALLBACK_LENGTH = 15.0F;   // 0.75s
    /** Фаза 3 (slash) — 0.3s. */
    public static final float SLASH_LENGTH = 6.0F;
    public static final float SLASH_IMPACT_TICK = 3.0F;
    /** Максимальное время ожидания отпускания ПКМ в фазе charge. */
    public static final float CHARGE_MAX_WAIT_TICKS = 100.0F; // 5 секунд

    // ---- Прыжок назад ----
    /** Старт прыжка внутри фазы 1 (тик анимации). */
    public static final float JUMP_START_TICK = 2.0F;
    /** Длительность прыжка (тики) — за это время игрок поднимается и опускается. */
    public static final float JUMP_DURATION_TICKS = 10.0F;
    /** Горизонтальная дистанция назад за прыжок (блоков). */
    public static final double JUMP_BACK_DISTANCE = 3.0D;
    /** Начальный вертикальный импульс прыжка (блоков/тик). */
    public static final double JUMP_UP_IMPULSE = 0.42D;
    /** Гравитация, применяемая к вертикали во время прыжка (блоков/тик²). */
    public static final double JUMP_GRAVITY = 0.08D;

    // ---- Удар ----
    public static final double FORWARD_LUNGE = 3.0D;
    public static final double HIT_RANGE = 4.5D;
    public static final double HIT_ANGLE_DEG = 100.0D;

    public static final int COOLDOWN_TICKS = 60;
    public static final int SERVER_COOLDOWN_TICKS = 80;

    private static final Map<UUID, Long> SERVER_COOLDOWN = new ConcurrentHashMap<>();

    /** Горизонтальный единичный вектор по yaw (в градусах). yaw=0 → +Z. */
    public static Vec3 flatLook(float yawDegrees) {
        float yawRad = yawDegrees * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(yawRad), 0.0D, Mth.cos(yawRad));
    }

    public enum GustKind {
        SLASH(List.of(DamageType.SLASHING, DamageType.PIERCING),
                Map.of(DamageType.SLASHING, 3.0F, DamageType.PIERCING, 2.0F)),
        PIERCE(List.of(DamageType.PIERCING),
                Map.of(DamageType.PIERCING, 5.0F));

        private final List<DamageType> types;
        private final Map<DamageType, Float> amounts;

        GustKind(List<DamageType> types, Map<DamageType, Float> amounts) {
            this.types = types;
            this.amounts = amounts;
        }
        public List<DamageType> types() { return types; }
        public Map<DamageType, Float> amounts() { return amounts; }
        public float total() {
            float t = 0.0F;
            for (float a : amounts.values()) t += a;
            return t;
        }
    }

    // =====================================================================
    // Packets
    // =====================================================================

    public record GustDodgeStart() implements CustomPacketPayload {
        public static final GustDodgeStart INSTANCE = new GustDodgeStart();
        public static final Type<GustDodgeStart> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "gust_dodge_start"));
        public static final StreamCodec<FriendlyByteBuf, GustDodgeStart> STREAM_CODEC =
                StreamCodec.of((buf, p) -> {}, buf -> INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GustDodgeSync(int entityId) implements CustomPacketPayload {
        public static final Type<GustDodgeSync> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "gust_dodge_sync"));
        public static final StreamCodec<FriendlyByteBuf, GustDodgeSync> STREAM_CODEC =
                StreamCodec.of(
                        (buf, p) -> buf.writeVarInt(p.entityId()),
                        buf -> new GustDodgeSync(buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Клиент → сервер: отпускание ПКМ в фазе charge → фаза slash. */
    public record GustSlashRelease(float yaw) implements CustomPacketPayload {
        public static final Type<GustSlashRelease> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "gust_slash_release"));
        public static final StreamCodec<FriendlyByteBuf, GustSlashRelease> STREAM_CODEC =
                StreamCodec.of(
                        (buf, p) -> buf.writeFloat(p.yaw()),
                        buf -> new GustSlashRelease(buf.readFloat()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Сервер → клиенты: синхронизация фазы charge. */
    public record GustChargeSync(int entityId) implements CustomPacketPayload {
        public static final Type<GustChargeSync> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "gust_charge_sync"));
        public static final StreamCodec<FriendlyByteBuf, GustChargeSync> STREAM_CODEC =
                StreamCodec.of(
                        (buf, p) -> buf.writeVarInt(p.entityId()),
                        buf -> new GustChargeSync(buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GustSlashSync(int entityId) implements CustomPacketPayload {
        public static final Type<GustSlashSync> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "gust_slash_sync"));
        public static final StreamCodec<FriendlyByteBuf, GustSlashSync> STREAM_CODEC =
                StreamCodec.of(
                        (buf, p) -> buf.writeVarInt(p.entityId()),
                        buf -> new GustSlashSync(buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // =====================================================================
    // Damage source
    // =====================================================================

    private static final class GustDamageSource extends TypedDamageSource {
        GustDamageSource(Holder<net.minecraft.world.damagesource.DamageType> vanillaType,
                         List<DamageType> damageCoreTypes, Entity attacker) {
            super(vanillaType, damageCoreTypes, attacker);
        }
        @Override public Entity getDirectEntity() { return null; }
        @Override public Vec3 getSourcePosition() {
            Entity attacker = getEntity();
            return attacker != null ? attacker.position() : null;
        }
    }

    // =====================================================================
    // Server
    // =====================================================================

    @EventBusSubscriber(modid = Damagecore_1_21_1_neo.MODID)
    public static final class Network {
        @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
            PayloadRegistrar registrar = event.registrar("1");
            registrar.playToServer(GustDodgeStart.TYPE, GustDodgeStart.STREAM_CODEC, Network::handleStart);
            registrar.playToServer(GustSlashRelease.TYPE, GustSlashRelease.STREAM_CODEC, Network::handleSlash);
            registrar.playToClient(GustDodgeSync.TYPE, GustDodgeSync.STREAM_CODEC, Network::handleDodgeSync);
            registrar.playToClient(GustChargeSync.TYPE, GustChargeSync.STREAM_CODEC, Network::handleChargeSync);
            registrar.playToClient(GustSlashSync.TYPE, GustSlashSync.STREAM_CODEC, Network::handleSlashSync);
        }

        private static void handleStart(GustDodgeStart payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) return;
                if (!player.isAlive() || player.isSpectator()) return;
                ItemStack stack = player.getMainHandItem();
                if (stack.isEmpty() || !HigherEnchants.has(stack, HigherEnchant.GUST_AIR)) return;

                long now = player.serverLevel().getGameTime();
                Long until = SERVER_COOLDOWN.get(player.getUUID());
                if (until != null && now < until) return;
                SERVER_COOLDOWN.put(player.getUUID(), now + SERVER_COOLDOWN_TICKS);

                // Синхронизация фазы dodge
                GustDodgeSync sync = new GustDodgeSync(player.getId());
                for (ServerPlayer other : player.serverLevel().players()) {
                    if (other != player) PacketDistributor.sendToPlayer(other, sync);
                }

                // Урон в фазе 1 (режущий) по конусу перед игроком
                applyAoe(player, GustKind.SLASH, HIT_RANGE, HIT_ANGLE_DEG, true);
            });
        }

        private static void handleSlash(GustSlashRelease payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) return;
                if (!player.isAlive() || player.isSpectator()) return;
                ItemStack stack = player.getMainHandItem();
                if (stack.isEmpty() || !HigherEnchants.has(stack, HigherEnchant.GUST_AIR)) return;

                float yaw = Float.isFinite(payload.yaw()) ? payload.yaw() : player.getYRot();

                // Синхронизация фазы slash
                GustSlashSync sync = new GustSlashSync(player.getId());
                for (ServerPlayer other : player.serverLevel().players()) {
                    if (other != player) PacketDistributor.sendToPlayer(other, sync);
                }

                // Урон в фазе 3 (колющий) + отбрасывание
                applyAoe(player, GustKind.PIERCE, HIT_RANGE, HIT_ANGLE_DEG, false);

                // Рывок вперёд на 3 блока в момент удара
                Vec3 flat = flatLook(yaw);
                Vec3 target = player.position().add(flat.scale(FORWARD_LUNGE));
                player.teleportTo(target.x, target.y, target.z);
                player.hurtMarked = true;
            });
        }

        private static void applyAoe(ServerPlayer player, GustKind kind,
                                     double range, double angleDeg, boolean pushForward) {
            Vec3 flat = flatLook(player.getYRot());
            double threshold = Math.cos(Math.toRadians(angleDeg * 0.5D));

            AABB area = player.getBoundingBox().inflate(range, 2.0D, range);
            var registry = player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
            var holder = registry.getHolderOrThrow(ModDamageTypes.TYPED_ATTACK);

            for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, area)) {
                if (target == player || !target.isAlive()) continue;
                Vec3 off = target.position().subtract(player.position());
                Vec3 flatOff = new Vec3(off.x, 0.0D, off.z);
                double d = flatOff.length();
                if (d < 0.01D || d > range) continue;
                if (flat.dot(flatOff.scale(1.0D / d)) < threshold) continue;

                for (var e : kind.amounts().entrySet()) {
                    DamageContext.add(target, e.getKey(), e.getValue());
                }
                target.hurt(new GustDamageSource(holder, kind.types(), player), kind.total());
                DamageContext.clear(target);

                Vec3 push = flat.scale(pushForward ? 1.6D : 1.2D).add(0.0D, 0.35D, 0.0D);
                target.push(push.x, push.y, push.z);
                target.hurtMarked = true;
            }
        }

        private static void handleDodgeSync(GustDodgeSync payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (FMLEnvironment.dist != Dist.CLIENT) return;
                Client.handleDodgeSync(payload);
            });
        }

        private static void handleChargeSync(GustChargeSync payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (FMLEnvironment.dist != Dist.CLIENT) return;
                Client.handleChargeSync(payload);
            });
        }

        private static void handleSlashSync(GustSlashSync payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (FMLEnvironment.dist != Dist.CLIENT) return;
                Client.handleSlashSync(payload);
            });
        }
    }

    // =====================================================================
    // Client
    // =====================================================================

    @EventBusSubscriber(modid = Damagecore_1_21_1_neo.MODID, value = Dist.CLIENT)
    public static final class Client {
        private static final Map<Integer, DodgeState> ACTIVE = new HashMap<>();
        private static final String[] ROTATABLE_BONES = {
                "body", "right_arm", "left_arm", "right_leg", "left_leg", "head", "torso",
                "right_item", "left_item"
        };

        @SubscribeEvent public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                    LAYER_ID, 2000,
                    player -> {
                        PlayerAnimationController controller = new PlayerAnimationController(
                                player, (c, s, a) -> PlayState.STOP);
                        controller.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
                        controller.setFirstPersonConfiguration(new FirstPersonConfiguration()
                                .setShowRightItem(true).setShowLeftItem(true));
                        return controller;
                    }));
        }

        @SubscribeEvent public static void onRightClick(PlayerInteractEvent.RightClickItem event) {
            if (event.getHand() != InteractionHand.MAIN_HAND) return;
            if (!(event.getEntity() instanceof AbstractClientPlayer player)) return;
            Minecraft mc = Minecraft.getInstance();
            if (player != mc.player) return;
            if (event.isCanceled()) return;
            if (player.isSpectator()) return;

            ItemStack stack = player.getMainHandItem();
            if (stack.isEmpty() || !HigherEnchants.has(stack, HigherEnchant.GUST_AIR)) return;
            if (player.getCooldowns().isOnCooldown(stack.getItem())) return;
            if (ACTIVE.containsKey(player.getId())) return;
            if (ManaBarElement.getMana() < ManaBarElement.FROSTY_STOMP_COST) return;

            PlayerAnimationController controller = controller(player);
            if (controller == null) return;

            if (!ManaBarElement.consumeMana(ManaBarElement.FROSTY_STOMP_COST)) return;

            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);

            // Стартуем фазу 1
            controller.triggerAnimation(DODGE_ANIMATION);
            DodgeState state = new DodgeState(player, true, stack.getItem());
            state.phase = Phase.DODGE;
            ACTIVE.put(player.getId(), state);
            PacketDistributor.sendToServer(GustDodgeStart.INSTANCE);
        }

        @SubscribeEvent public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) { ACTIVE.clear(); return; }
            if (mc.isPaused()) return;

            Iterator<Map.Entry<Integer, DodgeState>> it = ACTIVE.entrySet().iterator();
            while (it.hasNext()) {
                DodgeState state = it.next().getValue();
                AbstractClientPlayer player = state.player;
                if (player.isRemoved() || !player.isAlive() || player.level() != mc.level) {
                    PlayerAnimationController c = controller(player);
                    if (c != null) c.stop();
                    it.remove();
                    continue;
                }
                PlayerAnimationController controller = controller(player);
                if (controller == null) { it.remove(); continue; }

                state.age++;
                float tick = controller.getAnimationTicks();

                switch (state.phase) {
                    case DODGE -> tickDodge(state, player, controller, tick, it, mc);
                    case CHARGE -> tickCharge(state, player, controller, tick, it, mc);
                    case SLASH -> tickSlash(state, player, controller, tick, it, mc);
                }
            }
        }

        // -------------------------------------------------------------
        // Фаза 1: прыжок назад с подъёмом
        // -------------------------------------------------------------
        private static void tickDodge(DodgeState state, AbstractClientPlayer player,
                                      PlayerAnimationController controller,
                                      float tick, Iterator<Map.Entry<Integer, DodgeState>> it,
                                      Minecraft mc) {
            // Старт прыжка: один раз задаём начальный импульс
            if (!state.jumpStarted && tick >= JUMP_START_TICK) {
                state.jumpStarted = true;
                state.jumpTick = 0;
                Vec3 back = flatLook(player.getYRot()).scale(-JUMP_BACK_DISTANCE / JUMP_DURATION_TICKS);
                player.setDeltaMovement(back.x, JUMP_UP_IMPULSE, back.z);
                player.hurtMarked = true;
                player.setOnGround(false);
            }

            // Пока прыжок активен — каждый тик добавляем гравитацию и держим горизонталь
            if (state.jumpStarted && state.jumpTick < JUMP_DURATION_TICKS) {
                state.jumpTick++;

                double vx = player.getDeltaMovement().x;
                double vy = player.getDeltaMovement().y - JUMP_GRAVITY;
                double vz = player.getDeltaMovement().z;

                // Горизонталь: равномерное движение назад (если ещё не приземлились)
                Vec3 back = flatLook(player.getYRot()).scale(-JUMP_BACK_DISTANCE / JUMP_DURATION_TICKS);
                vx = back.x;
                vz = back.z;

                // Если приземлились — гасим вертикаль
                if (player.onGround() && vy < 0) {
                    vy = 0.0D;
                }

                player.setDeltaMovement(vx, vy, vz);
                player.hurtMarked = true;
            }

            float dodgeLen = length(DODGE_ANIMATION, DODGE_FALLBACK_LENGTH);
            if (tick >= dodgeLen - 0.5F) {
                // Переход в фазу 2 — charge (без урона, ждём отпускания ПКМ)
                state.phase = Phase.CHARGE;
                state.jumpStarted = false;
                state.jumpTick = 0;
                // Жёстко гасим инерцию, чтобы игрок застыл
                player.setDeltaMovement(0.0D, player.getDeltaMovement().y, 0.0D);
                player.hurtMarked = true;
                controller.triggerAnimation(CHARGE_ANIMATION);
            }
        }

        // -------------------------------------------------------------
        // Фаза 2: charge. Игрок застыл, ждём отпускания ПКМ.
        // -------------------------------------------------------------
        private static void tickCharge(DodgeState state, AbstractClientPlayer player,
                                       PlayerAnimationController controller,
                                       float tick, Iterator<Map.Entry<Integer, DodgeState>> it,
                                       Minecraft mc) {
            // 1) Удерживаем игрока на месте каждый тик charge
            player.setDeltaMovement(0.0D, player.getDeltaMovement().y, 0.0D);
            player.hurtMarked = true;

            // 2) Отпустил ПКМ → сразу фаза 3 (slash)
            boolean released = !mc.options.keyUse.isDown();
            if (released) {
                state.phase = Phase.SLASH;
                state.slashApplied = false;
                controller.triggerAnimation(SLASH_ANIMATION);
                return;
            }

            // 3) Таймаут ожидания — выходим без урона
            if (tick >= CHARGE_MAX_WAIT_TICKS) {
                fadeOut(controller);
                it.remove();
            }
        }

        // -------------------------------------------------------------
        // Фаза 3: slash. Удар + рывок вперёд на тике SLASH_IMPACT_TICK.
        // -------------------------------------------------------------
        private static void tickSlash(DodgeState state, AbstractClientPlayer player,
                                      PlayerAnimationController controller,
                                      float tick, Iterator<Map.Entry<Integer, DodgeState>> it,
                                      Minecraft mc) {
            if (!state.slashApplied && tick >= SLASH_IMPACT_TICK) {
                state.slashApplied = true;
                if (state.dealer) {
                    // Рывок вперёд на 3 блока
                    Vec3 flat = flatLook(player.getYRot());
                    Vec3 target = player.position().add(flat.scale(FORWARD_LUNGE));
                    player.teleportTo(target.x, target.y, target.z);
                    player.hurtMarked = true;
                    // Сообщаем серверу нанести урон и синхронизировать фазу
                    PacketDistributor.sendToServer(new GustSlashRelease(player.getYRot()));
                    player.getCooldowns().addCooldown(state.startItem, COOLDOWN_TICKS);
                    playSlashFx(player);
                }
            }
            if (tick >= SLASH_LENGTH - 0.5F) {
                fadeOut(controller);
                it.remove();
            }
        }

        public static void handleDodgeSync(GustDodgeSync payload) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            Entity e = mc.level.getEntity(payload.entityId());
            if (!(e instanceof AbstractClientPlayer player)) return;
            if (player == mc.player) return;
            if (ACTIVE.containsKey(player.getId())) return;
            PlayerAnimationController c = controller(player);
            if (c == null) return;
            c.triggerAnimation(DODGE_ANIMATION);
            DodgeState state = new DodgeState(player, false, ItemStack.EMPTY.getItem());
            state.phase = Phase.DODGE;
            ACTIVE.put(player.getId(), state);
        }

        public static void handleChargeSync(GustChargeSync payload) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            Entity e = mc.level.getEntity(payload.entityId());
            if (!(e instanceof AbstractClientPlayer player)) return;
            if (player == mc.player) return;
            PlayerAnimationController c = controller(player);
            if (c == null) return;
            c.triggerAnimation(CHARGE_ANIMATION);
        }

        public static void handleSlashSync(GustSlashSync payload) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            Entity e = mc.level.getEntity(payload.entityId());
            if (!(e instanceof AbstractClientPlayer player)) return;
            if (player == mc.player) return;
            PlayerAnimationController c = controller(player);
            if (c == null) return;
            c.triggerAnimation(SLASH_ANIMATION);
        }

        // ---- Утилиты ----

        private static PlayerAnimationController controller(AbstractClientPlayer player) {
            var layer = PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER_ID);
            return layer instanceof PlayerAnimationController c ? c : null;
        }

        private static float length(ResourceLocation id, float fallback) {
            Animation a = com.zigythebird.playeranim.animation.PlayerAnimResources.getAnimation(id);
            return a != null ? a.length() : fallback;
        }

        private static void playSlashFx(AbstractClientPlayer player) {
            var level = player.level();
            var random = player.getRandom();
            level.playLocalSound(player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.2F, false);
            for (int i = 0; i < 8; i++) {
                double a = random.nextDouble() * Math.PI * 2.0D;
                double r = 0.4D + random.nextDouble() * 1.2D;
                level.addParticle(net.minecraft.core.particles.ParticleTypes.SWEEP_ATTACK,
                        player.getX() + Math.cos(a) * r,
                        player.getY() + 0.5D + random.nextDouble() * 0.6D,
                        player.getZ() + Math.sin(a) * r,
                        0.0D, 0.0D, 0.0D);
            }
        }

        private static void fadeOut(PlayerAnimationController controller) {
            for (String boneName : ROTATABLE_BONES) {
                AdvancedPlayerAnimBone bone = controller.getBone(boneName);
                if (bone == null) continue;
                bone.setRotX(wrapRadians(bone.getRotX()));
                bone.setRotY(wrapRadians(bone.getRotY()));
                bone.setRotZ(wrapRadians(bone.getRotZ()));
            }
            RawAnimation wait = RawAnimation.begin().thenWait(20);
            controller.replaceAnimationWithFade(
                    AbstractFadeModifier.standardFadeIn(8, EasingType.EASE_IN_OUT_SINE), wait);
        }

        private static float wrapRadians(float r) {
            float tp = (float) (Math.PI * 2.0D);
            float v = r % tp;
            if (v >= Math.PI) v -= tp;
            else if (v < -Math.PI) v += tp;
            return v;
        }

        private enum Phase { DODGE, CHARGE, SLASH }

        private static final class DodgeState {
            final AbstractClientPlayer player;
            final boolean dealer;
            final Item startItem;
            int age;
            boolean jumpStarted;
            float jumpTick;
            boolean slashApplied;
            Phase phase = Phase.DODGE;
            DodgeState(AbstractClientPlayer player, boolean dealer, Item startItem) {
                this.player = player;
                this.dealer = dealer;
                this.startItem = startItem;
            }
        }
    }
}