package ru.imaginaerum.damagecore.library_enchantments.frosty_stomp;

import com.zigythebird.playeranim.animation.PlayerAnimResources;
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
import net.minecraft.client.particle.Particle;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import ru.imaginaerum.damagecore.Damagecore_1_21_1_neo;
import ru.imaginaerum.damagecore.entity.ModEntities;
import ru.imaginaerum.damagecore.entity.ice_spikes.IceSpikeEntity;
import ru.imaginaerum.damagecore.hud.elements.ManaBarElement;
import ru.imaginaerum.damagecore.library_damage.DamageContext;
import ru.imaginaerum.damagecore.library_damage.DamageType;
import ru.imaginaerum.damagecore.library_damage.ModDamageTypes;
import ru.imaginaerum.damagecore.library_damage.TypedDamageSource;
import ru.imaginaerum.damagecore.library_enchantments.HigherEnchant;
import ru.imaginaerum.damagecore.library_enchantments.HigherEnchants;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class HigherEnchantFrostyStomp {
    public static final ResourceLocation LAYER_ID =
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "frosty_stomp");
    public static final ResourceLocation STOMP_ANIMATION =
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "frosty_stomp");

    /** Тick анимации, на котором считается, что нога коснулась земли. */
    public static final float STOMP_IMPACT_TICK = 10.0F;

    public static final float CONE_ANGLE_DEGREES = 90.0F;
    public static final double CONE_RANGE = 5.0D;
    public static final int COOLDOWN_TICKS = 40;

    // ---- Постоянная зона ----
    public static final int ZONE_DURATION_TICKS = 160;   // 8 сек
    public static final int ZONE_DAMAGE_INTERVAL = 20;   // 1 урон/сек
    public static final float ZONE_DAMAGE_AMOUNT = 1.0F;

    private static final double ZONE_RADIUS = CONE_RANGE;
    private static final float ZONE_HALF_ANGLE_RAD =
            (float) Math.toRadians(CONE_ANGLE_DEGREES * 0.5D);
    private static final double ZONE_VERTICAL_TOLERANCE = 3.0D;

    private static final int SERVER_COOLDOWN_TICKS = 73;
    private static final Map<UUID, Long> SERVER_COOLDOWN = new ConcurrentHashMap<>();

    /** Активные зоны по измерению. */
    private static final Map<ResourceKey<Level>, List<ServerZone>> SERVER_ZONES = new ConcurrentHashMap<>();

    public enum HitKind {
        STOMP(List.of(DamageType.COLD, DamageType.PIERCING),
                Map.of(DamageType.COLD, 4.0F, DamageType.PIERCING, 2.0F));

        private final List<DamageType> types;
        private final Map<DamageType, Float> amounts;

        HitKind(List<DamageType> types, Map<DamageType, Float> amounts) {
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

    public record FrostyStompStart() implements CustomPacketPayload {
        public static final FrostyStompStart INSTANCE = new FrostyStompStart();
        public static final Type<FrostyStompStart> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "frosty_stomp_start"));
        public static final StreamCodec<FriendlyByteBuf, FrostyStompStart> STREAM_CODEC =
                StreamCodec.of((buf, packet) -> {}, buf -> INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record FrostyStompSync(int entityId) implements CustomPacketPayload {
        public static final Type<FrostyStompSync> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "frosty_stomp_sync"));
        public static final StreamCodec<FriendlyByteBuf, FrostyStompSync> STREAM_CODEC =
                StreamCodec.of(
                        (buf, packet) -> buf.writeVarInt(packet.entityId()),
                        buf -> new FrostyStompSync(buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record FrostyStompHit(int targetId, int kind) implements CustomPacketPayload {
        public static final Type<FrostyStompHit> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "frosty_stomp_hit"));
        public static final StreamCodec<FriendlyByteBuf, FrostyStompHit> STREAM_CODEC =
                StreamCodec.of(
                        (buf, packet) -> { buf.writeVarInt(packet.targetId()); buf.writeByte(packet.kind()); },
                        buf -> new FrostyStompHit(buf.readVarInt(), buf.readUnsignedByte()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Клиент → сервер: создать зону в текущей позиции/повороте игрока. */
    public record FrostyStompZone(float yaw) implements CustomPacketPayload {
        public static final Type<FrostyStompZone> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "frosty_stomp_zone"));
        public static final StreamCodec<FriendlyByteBuf, FrostyStompZone> STREAM_CODEC =
                StreamCodec.of(
                        (buf, p) -> buf.writeFloat(p.yaw()),
                        buf -> new FrostyStompZone(buf.readFloat()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Сервер → другие клиенты: визуальная зона инея. */
    public record FrostyStompZoneSync(int ownerEntityId,
                                      double cx, double cy, double cz,
                                      float yaw,
                                      double radius,
                                      int durationTicks) implements CustomPacketPayload {
        public static final Type<FrostyStompZoneSync> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "frosty_stomp_zone_sync"));
        public static final StreamCodec<FriendlyByteBuf, FrostyStompZoneSync> STREAM_CODEC =
                StreamCodec.of(
                        (buf, p) -> {
                            buf.writeVarInt(p.ownerEntityId());
                            buf.writeDouble(p.cx());
                            buf.writeDouble(p.cy());
                            buf.writeDouble(p.cz());
                            buf.writeFloat(p.yaw());
                            buf.writeDouble(p.radius());
                            buf.writeVarInt(p.durationTicks());
                        },
                        buf -> new FrostyStompZoneSync(
                                buf.readVarInt(),
                                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                                buf.readFloat(), buf.readDouble(), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // =====================================================================
    // Damage source
    // =====================================================================

    private static final class FrostyStompDamageSource extends TypedDamageSource {
        FrostyStompDamageSource(Holder<net.minecraft.world.damagesource.DamageType> vanillaType,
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
    // Server-side zone
    // =====================================================================

    private static final class ServerZone {
        final Vec3 center;
        final float yaw;
        final double radius;
        final float halfAngle;
        final UUID owner;
        int remainingTicks;
        int damageTimer;

        ServerZone(Vec3 center, float yaw, double radius, float halfAngle, UUID owner) {
            this.center = center;
            this.yaw = yaw;
            this.radius = radius;
            this.halfAngle = halfAngle;
            this.owner = owner;
            this.remainingTicks = ZONE_DURATION_TICKS;
            this.damageTimer = 0;
        }
        private final Map<BlockPos, BlockState[]> changes = new HashMap<>(); // {было, поставили}

        private final Set<BlockPos> claims = new HashSet<>();

        void freezeTerrain(ServerLevel level) {
            int r = Mth.ceil(radius);
            int cx = Mth.floor(center.x), cz = Mth.floor(center.z);
            BlockState snow = Blocks.SNOW.defaultBlockState();
            BlockState ice = Blocks.ICE.defaultBlockState();

            for (int bx = cx - r; bx <= cx + r; bx++) {
                for (int bz = cz - r; bz <= cz + r; bz++) {
                    if (!contains(new Vec3(bx + 0.5D, center.y, bz + 0.5D))) continue;
                    Surface s = findSurface(level, bx, center.y, bz);
                    if (s == null) continue;

                    if (s.water()) {
                        if (level.isUnobstructed(ice, s.pos(), CollisionContext.empty())) {
                            change(level, s.pos(), ice);
                        }
                    } else if (level.getBlockState(s.pos()).is(Blocks.ICE)) {
                        change(level, s.pos(), ice);              // лёд другой зоны — тоже занимаем
                    } else {
                        BlockPos up = s.pos().above();
                        BlockState above = level.getBlockState(up);
                        if (above.is(Blocks.SNOW)) {
                            change(level, up, snow);              // снег другой зоны — занимаем
                        } else if ((above.isAir() || (above.canBeReplaced() && above.getFluidState().isEmpty()))
                                && snow.canSurvive(level, up)) {
                            change(level, up, snow);
                        }
                    }
                }
            }
        }

        private void change(ServerLevel level, BlockPos pos, BlockState newState) {
            var map = FROZEN.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
            FrozenBlock fb = map.get(pos);
            if (fb != null) {
                if (level.getBlockState(pos).equals(fb.placed)) {
                    if (claims.add(pos)) fb.refs++;               // уже заморожено другой зоной
                    return;
                }
                map.remove(pos);                                   // блок успели изменить — запись устарела
            }
            BlockState old = level.getBlockState(pos);
            if (level.setBlock(pos, newState, Block.UPDATE_ALL)) {
                map.put(pos, new FrozenBlock(old, newState));
                claims.add(pos);
            }
        }

        void restoreTerrain(ServerLevel level) {
            var map = FROZEN.get(level.dimension());
            if (map != null) {
                for (BlockPos pos : claims) {
                    FrozenBlock fb = map.get(pos);
                    if (fb == null) continue;
                    if (--fb.refs > 0) continue;                   // ещё держит другая зона
                    map.remove(pos);
                    if (level.hasChunkAt(pos) && level.getBlockState(pos).equals(fb.placed)) {
                        level.setBlock(pos, fb.original, Block.UPDATE_ALL);
                    }
                }
            }
            claims.clear();
        }
        boolean contains(Vec3 pos) {
            Vec3 off = pos.subtract(center);
            if (Math.abs(off.y) > ZONE_VERTICAL_TOLERANCE) return false;
            double dx = off.x, dz = off.z;
            double distSq = dx * dx + dz * dz;
            if (distSq < 1.0E-4D || distSq > radius * radius) return false;
            double dist = Math.sqrt(distSq);
            double yawRad = Math.toRadians(yaw);
            double dirX = -Math.sin(yawRad);
            double dirZ = Math.cos(yawRad);
            double dot = (dx * dirX + dz * dirZ) / dist;
            return dot >= Math.cos(halfAngle);
        }

        /** @return true если зона ещё жива. */
        boolean tick(ServerLevel level) {
            remainingTicks--;
            damageTimer--;
            if (remainingTicks <= 0) {
                restoreTerrain(level);
                return false;
            }

            AABB area = new AABB(center, center)
                    .inflate(radius, ZONE_VERTICAL_TOLERANCE, radius);
            List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, area);
            if (entities.isEmpty()) {
                if (damageTimer <= 0) damageTimer = ZONE_DAMAGE_INTERVAL;
                return true;
            }

            boolean damageTick = damageTimer <= 0;
            var registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
            var holder = registry.getHolderOrThrow(ModDamageTypes.TYPED_ATTACK);
            Entity ownerEntity = owner != null ? level.getPlayerByUUID(owner) : null;

            for (LivingEntity target : entities) {
                if (!target.isAlive()) continue;
                if (!contains(target.position())) continue;

                // Визуальный «иней» — синий оттенок, но не доводим до полной заморозки,
                // чтобы не складывать с ванильным freeze-уроном.
                int max = target.getTicksRequiredToFreeze();
                int cur = target.getTicksFrozen();
                if (cur < max - 1) {
                    target.setTicksFrozen(Math.min(cur + 3, max - 1));
                }

                if (damageTick) {
                    DamageContext.add(target, DamageType.COLD, ZONE_DAMAGE_AMOUNT);
                    target.hurt(new FrostyStompDamageSource(
                            holder, List.of(DamageType.COLD), ownerEntity), ZONE_DAMAGE_AMOUNT);
                    DamageContext.clear(target);

                    target.addEffect(new MobEffectInstance(
                            MobEffects.MOVEMENT_SLOWDOWN,
                            ZONE_DAMAGE_INTERVAL * 2, 0, false, false, false));
                }
            }
            if (damageTick) damageTimer = ZONE_DAMAGE_INTERVAL;
            return true;
        }
    }
    private static final class FrozenBlock {
        final BlockState original, placed;
        int refs = 1;
        FrozenBlock(BlockState original, BlockState placed) {
            this.original = original;
            this.placed = placed;
        }
    }
    private static final Map<ResourceKey<Level>, Map<BlockPos, FrozenBlock>> FROZEN = new ConcurrentHashMap<>();
    private static void registerZone(ServerLevel level, ServerZone zone) {
        SERVER_ZONES.computeIfAbsent(level.dimension(), k -> new ArrayList<>()).add(zone);
    }
    /**
     * Ищет верх твёрдой поверхности в колонке (x, z) около высоты refY.
     * Возвращает Y поверхности или NaN, если подходящей земли нет.
     */
    private record Surface(BlockPos pos, boolean water, double topY) {}

    private static Surface findSurface(Level level, int bx, double refY, int bz) {
        int startY = Mth.floor(refY) + 1;
        int minY = Mth.floor(refY) - 4;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = startY; y >= minY; y--) {
            pos.set(bx, y, bz);
            BlockState state = level.getBlockState(pos);
            BlockPos abovePos = pos.above();
            BlockState above = level.getBlockState(abovePos);

            // Поверхность воды
            if (state.is(Blocks.WATER)) {
                if (above.getFluidState().isEmpty()
                        && above.getCollisionShape(level, abovePos).isEmpty()) {
                    return new Surface(pos.immutable(), true, y + 1.0D);
                }
                continue;
            }

            // Твёрдая земля (или уже лёд)
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            if (!above.getCollisionShape(level, abovePos).isEmpty()) continue;
            if (!above.getFluidState().isEmpty()) continue;
            return new Surface(pos.immutable(), false, y + shape.max(Direction.Axis.Y));
        }
        return null;
    }
    // =====================================================================
    // Network
    // =====================================================================

    @EventBusSubscriber(modid = Damagecore_1_21_1_neo.MODID)
    public static final class Network {
        @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
            PayloadRegistrar registrar = event.registrar("1");
            registrar.playToServer(FrostyStompStart.TYPE, FrostyStompStart.STREAM_CODEC, Network::handleStart);
            registrar.playToServer(FrostyStompHit.TYPE, FrostyStompHit.STREAM_CODEC, Network::handleHit);
            registrar.playToServer(FrostyStompZone.TYPE, FrostyStompZone.STREAM_CODEC, Network::handleZone);
            registrar.playToClient(FrostyStompSync.TYPE, FrostyStompSync.STREAM_CODEC, Network::handleSync);
            registrar.playToClient(FrostyStompZoneSync.TYPE, FrostyStompZoneSync.STREAM_CODEC, Network::handleZoneSync);
        }
        @SubscribeEvent public static void onServerStopping(ServerStoppingEvent event) {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                List<ServerZone> zones = SERVER_ZONES.remove(level.dimension());
                if (zones != null) zones.forEach(z -> z.restoreTerrain(level));
            }
        }
        @SubscribeEvent public static void onServerTick(ServerTickEvent.Post event) {
            MinecraftServer server = event.getServer();
            for (ServerLevel level : server.getAllLevels()) {
                List<ServerZone> zones = SERVER_ZONES.get(level.dimension());
                if (zones == null || zones.isEmpty()) continue;
                zones.removeIf(zone -> !zone.tick(level));
            }
        }

        private static void handleStart(FrostyStompStart payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) return;
                if (!player.isAlive() || player.isSpectator()) return;
                ItemStack stack = player.getMainHandItem();
                if (stack.isEmpty() || !HigherEnchants.has(stack, HigherEnchant.FROSTY_STOMP)) return;

                long now = player.serverLevel().getGameTime();
                Long until = SERVER_COOLDOWN.get(player.getUUID());
                if (until != null && now < until) return;
                SERVER_COOLDOWN.put(player.getUUID(), now + SERVER_COOLDOWN_TICKS);

                FrostyStompSync sync = new FrostyStompSync(player.getId());
                for (ServerPlayer other : player.serverLevel().players()) {
                    if (other != player) PacketDistributor.sendToPlayer(other, sync);
                }
            });
        }

        private static void handleHit(FrostyStompHit payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) return;
                if (!player.isAlive() || player.isSpectator()) return;
                ItemStack stack = player.getMainHandItem();
                if (stack.isEmpty() || !HigherEnchants.has(stack, HigherEnchant.FROSTY_STOMP)) return;

                HitKind[] kinds = HitKind.values();
                if (payload.kind() < 0 || payload.kind() >= kinds.length) return;
                HitKind kind = kinds[payload.kind()];

                Entity entity = player.level().getEntity(payload.targetId());
                if (!(entity instanceof LivingEntity target)) return;
                if (target == player || !target.isAlive()) return;
                double maxSq = (CONE_RANGE + 2.0D) * (CONE_RANGE + 2.0D);
                if (player.distanceToSqr(target) > maxSq) return;

                var registry = player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
                var holder = registry.getHolderOrThrow(ModDamageTypes.TYPED_ATTACK);
                for (var entry : kind.amounts().entrySet()) {
                    DamageContext.add(target, entry.getKey(), entry.getValue());
                }
                target.hurt(new FrostyStompDamageSource(holder, kind.types(), player), kind.total());
                DamageContext.clear(target);
            });
        }

        private static void handleZone(FrostyStompZone payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) return;
                if (!player.isAlive() || player.isSpectator()) return;
                ItemStack stack = player.getMainHandItem();
                if (stack.isEmpty() || !HigherEnchants.has(stack, HigherEnchant.FROSTY_STOMP)) return;

                float yaw = Float.isFinite(payload.yaw()) ? payload.yaw() : player.getYRot();
                Vec3 center = player.position();
                ServerZone zone = new ServerZone(center, yaw, ZONE_RADIUS,
                        ZONE_HALF_ANGLE_RAD, player.getUUID());
                registerZone(player.serverLevel(), zone);
                zone.freezeTerrain(player.serverLevel());   // <-- снег и лёд

                RandomSource random = player.level().random;
                int spikeCount = 16 + random.nextInt(7); // 8–12 шипов
                int placed = 0;
                int attempts = 0;

// больше попыток, чем шипов: часть точек может оказаться над пропастью/водой
                while (placed < spikeCount && attempts < spikeCount * 4) {
                    attempts++;

                    // Случайная точка внутри конуса
                    double r = ZONE_RADIUS * Math.sqrt(random.nextDouble());
                    double theta = (random.nextDouble() * 2.0 - 1.0) * ZONE_HALF_ANGLE_RAD;
                    double worldAngle = Math.toRadians(yaw) + theta;

                    double x = center.x + r * -Math.sin(worldAngle);
                    double z = center.z + r * Math.cos(worldAngle);

                    Surface surface = findSurface(player.level(), Mth.floor(x), center.y, Mth.floor(z));
                    if (surface == null) continue;
                    double groundY = surface.topY();
                    if (Double.isNaN(groundY)) continue;   // нет земли — пробуем другую точку

                    IceSpikeEntity spike = new IceSpikeEntity(ModEntities.ICE_SPIKE.get(), player.level());
                    // -0.05: основание чуть утоплено в блок, чтобы не было щели
                    spike.moveTo(x, groundY - 0.05D, z, random.nextFloat() * 360f, 0f);
                    // ice_spike_1 — 25%, ice_spike_2 — 75%
                    int variant = random.nextInt(10) == 0 ? 0 : 1;
                    float tilt = (random.nextFloat() * 90f) - 45f;
                    spike.setupSpike(variant, tilt);
                    player.level().addFreshEntity(spike);
                    placed++;
                }
                FrostyStompZoneSync sync = new FrostyStompZoneSync(
                        player.getId(), center.x, center.y, center.z, yaw, ZONE_RADIUS, ZONE_DURATION_TICKS);
                for (ServerPlayer other : player.serverLevel().players()) {
                    if (other != player) PacketDistributor.sendToPlayer(other, sync);
                }
            });
        }

        private static void handleSync(FrostyStompSync payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (FMLEnvironment.dist != Dist.CLIENT) return;
                Client.handleSync(payload);
            });
        }

        private static void handleZoneSync(FrostyStompZoneSync payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (FMLEnvironment.dist != Dist.CLIENT) return;
                Client.handleZoneSync(payload);
            });
        }
    }

    // =====================================================================
    // Client
    // =====================================================================

    @EventBusSubscriber(modid = Damagecore_1_21_1_neo.MODID, value = Dist.CLIENT)
    public static final class Client {
        private static final Map<Integer, StompState> ACTIVE = new HashMap<>();
        private static final List<ClientZone> ZONES = new ArrayList<>();
        private static final String[] ROTATABLE_BONES = {
                "body", "right_arm", "left_arm", "right_leg", "left_leg", "head", "torso",
                "right_item", "left_item"
        };
        private static void spawnMist(Level level, double x, double y, double z) {
            var random = level.getRandom();
            var particle = Minecraft.getInstance().particleEngine.createParticle(
                    ParticleTypes.CLOUD, x, y, z, 0.0D, 0.0D, 0.0D);
            if (particle == null) return;

            // почти неподвижный лёгкий дрейф
            particle.setParticleSpeed(
                    (random.nextDouble() - 0.5D) * 0.004D,
                    0.0005D + random.nextDouble() * 0.002D,
                    (random.nextDouble() - 0.5D) * 0.004D);
            particle.setLifetime(35 + random.nextInt(25));          // дольше висит
            particle.scale(1.4F + random.nextFloat() * 1.2F);       // крупнее — «туман»
            particle.setColor(0.85F, 0.95F, 1.0F);                  // холодный оттенок
        }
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

            Minecraft minecraft = Minecraft.getInstance();
            if (player != minecraft.player) return;
            if (event.isCanceled()) return;
            if (player.isSpectator()) return;

            ItemStack stack = player.getMainHandItem();
            if (stack.isEmpty() || !HigherEnchants.has(stack, HigherEnchant.FROSTY_STOMP)) return;
            if (player.getCooldowns().isOnCooldown(stack.getItem())) return;
            if (ACTIVE.containsKey(player.getId())) return;
            if (ManaBarElement.getMana() < ManaBarElement.FROSTY_STOMP_COST) return;
            PlayerAnimationController controller = controller(player);
            if (controller == null) return;

            if (!ManaBarElement.consumeMana(ManaBarElement.FROSTY_STOMP_COST)) return;

            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);

            controller.triggerAnimation(STOMP_ANIMATION);
            ACTIVE.put(player.getId(), new StompState(player, true, stack.getItem()));
            PacketDistributor.sendToServer(FrostyStompStart.INSTANCE);
        }

        @SubscribeEvent public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || minecraft.player == null) {
                ACTIVE.clear();
                for (ClientZone z : ZONES) z.discard();
                ZONES.clear();
                return;
            }
            if (minecraft.isPaused()) return;

            // ---- Анимации топота ----
            Iterator<Map.Entry<Integer, StompState>> it = ACTIVE.entrySet().iterator();
            while (it.hasNext()) {
                StompState state = it.next().getValue();
                AbstractClientPlayer player = state.player;

                if (player.isRemoved() || !player.isAlive() || player.level() != minecraft.level) {
                    PlayerAnimationController stopped = controller(player);
                    if (stopped != null) stopped.stop();
                    it.remove();
                    continue;
                }
                PlayerAnimationController controller = controller(player);
                if (controller == null) { it.remove(); continue; }

                state.age++;
                float tick = controller.getAnimationTicks();
                boolean animDone = tick >= length(STOMP_ANIMATION) - 0.5F;

                if (!state.stompDone && (tick >= STOMP_IMPACT_TICK || animDone)) {
                    state.stompDone = true;

                    player.level().playLocalSound(player.getX(), player.getY(), player.getZ(),
                            SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F, false);
                    player.level().playLocalSound(player.getX(), player.getY(), player.getZ(),
                            SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.5F, false);

                    spawnImpactBurst(player);

                    if (state.dealer) {
                        stompHit(player);
                        PacketDistributor.sendToServer(new FrostyStompZone(player.getYRot()));
                        addClientZone(player.getId(), player.position(),
                                player.getYRot(), ZONE_RADIUS, ZONE_HALF_ANGLE_RAD, ZONE_DURATION_TICKS);
                        player.getCooldowns().addCooldown(state.startItem, COOLDOWN_TICKS);
                    }
                }

                if (animDone || state.age > 100) {
                    fadeOut(controller);
                    it.remove();
                }
            }

            // ---- Постоянные зоны инея ----
            Level level = minecraft.level;
            Iterator<ClientZone> zit = ZONES.iterator();
            while (zit.hasNext()) {
                ClientZone zone = zit.next();
                zone.remainingTicks--;
                if (zone.remainingTicks <= 0) {
                    zone.discard();
                    zit.remove();
                    continue;
                }
                zone.render(level);
            }
        }

        public static void handleSync(FrostyStompSync payload) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || minecraft.player == null) return;
            Entity entity = minecraft.level.getEntity(payload.entityId());
            if (!(entity instanceof AbstractClientPlayer player)) return;
            if (player == minecraft.player) return;
            if (ACTIVE.containsKey(player.getId())) return;

            PlayerAnimationController controller = controller(player);
            if (controller == null) return;

            controller.triggerAnimation(STOMP_ANIMATION);
            ACTIVE.put(player.getId(), new StompState(player, false, ItemStack.EMPTY.getItem()));
        }

        public static void handleZoneSync(FrostyStompZoneSync payload) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || minecraft.player == null) return;
            if (minecraft.level.getEntity(payload.ownerEntityId()) == minecraft.player) return;

            addClientZone(payload.ownerEntityId(),
                    new Vec3(payload.cx(), payload.cy(), payload.cz()),
                    payload.yaw(), payload.radius(), ZONE_HALF_ANGLE_RAD, payload.durationTicks());
        }

        // -------------------------------------------------------------
        // Утилиты
        // -------------------------------------------------------------

        private static void addClientZone(int ownerId, Vec3 center, float yaw,
                                          double radius, float halfAngle, int duration) {
            ZONES.add(new ClientZone(ownerId, center, yaw, radius, halfAngle, duration));
        }

        private static PlayerAnimationController controller(AbstractClientPlayer player) {
            var layer = PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER_ID);
            return layer instanceof PlayerAnimationController c ? c : null;
        }

        private static float length(ResourceLocation id) {
            Animation a = PlayerAnimResources.getAnimation(id);
            return a != null ? a.length() : 20.0F;
        }

        private static void stompHit(AbstractClientPlayer player) {
            Vec3 look = player.getLookAngle();
            Vec3 flat = new Vec3(look.x, 0.0D, look.z);
            if (flat.lengthSqr() < 1.0E-4D) flat = new Vec3(0.0D, 0.0D, 1.0D);
            flat = flat.normalize();
            double threshold = Math.cos(Math.toRadians(CONE_ANGLE_DEGREES * 0.5D));

            AABB area = player.getBoundingBox().inflate(CONE_RANGE, 2.0D, CONE_RANGE);
            for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, area)) {
                if (target == player || !target.isAlive()) continue;
                Vec3 off = target.position().subtract(player.position());
                Vec3 flatOff = new Vec3(off.x, 0.0D, off.z);
                double d = flatOff.length();
                if (d < 0.01D || d > CONE_RANGE) continue;
                if (flat.dot(flatOff.scale(1.0D / d)) < threshold) continue;
                PacketDistributor.sendToServer(new FrostyStompHit(target.getId(), HitKind.STOMP.ordinal()));
            }
        }

        private static void spawnImpactBurst(AbstractClientPlayer player) {
            var level = player.level();
            var random = player.getRandom();

            // Мягкий разлёт снежинок по кругу — горизонтальный, без подскока вверх
            int ring = 24;
            for (int i = 0; i < 10; i++) {
                double a = random.nextDouble() * Math.PI * 2.0D;
                double r = 0.3D + random.nextDouble() * 1.5D;
                spawnMist(level,
                        player.getX() + Math.cos(a) * r,
                        player.getY() + 0.1D + random.nextDouble() * 0.3D,
                        player.getZ() + Math.sin(a) * r);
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
            RawAnimation wait = RawAnimation.begin().thenWait(28);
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
        /** Маленькая снежинка, которая висит у якоря и плавно покачивается. */
        private static final class Mote {
            final double bx, by, bz;      // точка, вокруг которой качается
            final double ax, ay, az;      // амплитуды (в блоках)
            final double fx, fy, fz;      // частоты
            final double px, py, pz;      // фазы
            final float size;
            Particle particle;

            Mote(Vec3 anchor, java.util.Random rnd) {
                this.bx = anchor.x;
                this.by = anchor.y + 0.15D + rnd.nextDouble() * 1.2D;
                this.bz = anchor.z;
                this.ax = 0.10D + rnd.nextDouble() * 0.15D;
                this.ay = 0.04D + rnd.nextDouble() * 0.08D;
                this.az = 0.10D + rnd.nextDouble() * 0.15D;
                this.fx = 0.04D + rnd.nextDouble() * 0.04D;
                this.fy = 0.05D + rnd.nextDouble() * 0.05D;
                this.fz = 0.04D + rnd.nextDouble() * 0.04D;
                this.px = rnd.nextDouble() * Math.PI * 2.0D;
                this.py = rnd.nextDouble() * Math.PI * 2.0D;
                this.pz = rnd.nextDouble() * Math.PI * 2.0D;
                this.size = 0.5F + rnd.nextFloat() * 0.4F;   // маленькие
            }

            void tick(int age, int remainingTicks) {
                if (particle == null || !particle.isAlive()) {
                    particle = Minecraft.getInstance().particleEngine.createParticle(
                            ParticleTypes.SNOWFLAKE, bx, by, bz, 0.0D, 0.0D, 0.0D);
                    if (particle == null) return;
                    particle.setLifetime(remainingTicks + 40);
                    particle.scale(size);
                }
                particle.setParticleSpeed(0.0D, 0.0D, 0.0D);   // гасим гравитацию и разброс
                particle.setPos(
                        bx + Math.sin(age * fx + px) * ax,
                        by + Math.sin(age * fy + py) * ay,
                        bz + Math.cos(age * fz + pz) * az);
            }

            void discard() {
                if (particle != null) particle.remove();
                particle = null;
            }
        }
        private static final class StompState {
            final AbstractClientPlayer player;
            final boolean dealer;
            final Item startItem;
            final Set<Integer> hits = new HashSet<>();
            int age;
            boolean stompDone;
            StompState(AbstractClientPlayer player, boolean dealer, Item startItem) {
                this.player = player;
                this.dealer = dealer;
                this.startItem = startItem;
            }
        }

        /** Клиентская визуальная зона: конус с фиксированными точками-якорями для сосулек. */
        /** Клиентская визуальная зона: конус с постоянными покачивающимися снежинками. */
        private static final class ClientZone {
            final int ownerEntityId;
            final Vec3 center;
            final float yaw;
            final double radius;
            final float halfAngle;
            final List<Vec3> anchors = new ArrayList<>();
            final List<Mote> motes = new ArrayList<>();
            int remainingTicks;
            int age;

            ClientZone(int ownerEntityId, Vec3 center, float yaw,
                       double radius, float halfAngle, int durationTicks) {
                this.ownerEntityId = ownerEntityId;
                this.center = center;
                this.yaw = yaw;
                this.radius = radius;
                this.halfAngle = halfAngle;
                this.remainingTicks = durationTicks;

                var rnd = new java.util.Random();
                int count = 26;
                double yawRad = Math.toRadians(yaw);
                for (int i = 0; i < count; i++) {
                    double r = radius * Math.sqrt(rnd.nextDouble());
                    double theta = (rnd.nextDouble() * 2.0D - 1.0D) * halfAngle;
                    double a = yawRad + theta;
                    double x = center.x + r * -Math.sin(a);
                    double z = center.z + r * Math.cos(a);
                    anchors.add(new Vec3(x, center.y + 0.05D, z));
                }
            }

            void render(Level level) {
                age++;
                if (motes.isEmpty()) {
                    var rnd = new java.util.Random();
                    for (Vec3 anchor : anchors) {
                        motes.add(new Mote(anchor, rnd));
                        motes.add(new Mote(anchor, rnd));   // по 2 на якорь, ~52 штуки
                    }
                }
                for (Mote m : motes) m.tick(age, remainingTicks);
            }

            void discard() {
                for (Mote m : motes) m.discard();
                motes.clear();
            }
        }
    }
}