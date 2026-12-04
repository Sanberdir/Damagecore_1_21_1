package ru.imaginaerum.damagecore.library_enchantments.amethyst_punishment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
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
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ru.imaginaerum.damagecore.Damagecore_1_21_1_neo;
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

/**
 * Аметистовая кара.
 *
 * Хронология (тики, 20 = 1 сек):
 *   0 ..  12  — игрок с силой втыкает меч (0.6 сек).
 *   12        — УДАР В ЗЕМЛЮ: от игрока бегут светящиеся трещины-«молнии»,
 *               по ним вырастают аметисты (чем дальше — тем крупнее). Кристаллы бьют режущим + колющим.
 *   12 .. 26  — игрок выдёргивает меч (14 тиков).
 *   26        — УДАРНАЯ ВОЛНА: отбрасывает всех вокруг, дробящий урон. Волна идёт от игрока наружу,
 *               за ней кристаллы ныряют в землю, а когда кристалл скрылся — под ним гаснет и полоса.
 *
 * Анимация: assets/.../animations/amethyst_punishment (длина 26 тиков = 1.3 сек:
 * касание землёй на 12-м тике, меч выдернут на 26-м).
 *
 * Кристаллы — ванильные BlockDisplay (amethyst_cluster), поэтому отдельный рендерер/сущность не нужны.
 * Светящиеся трещины рисуются на клиенте (RenderType.lightning) по точкам, присланным сервером.
 */
public final class HigherEnchantAmethystPunishment {
    public static final ResourceLocation LAYER_ID =
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "amethyst_punishment");
    public static final ResourceLocation PUNISH_ANIMATION =
            ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "amethyst_punishment");

    // =====================================================================
    // Настройки
    // =====================================================================

    // ---- Типы урона (если в твоём enum DamageType названия другие — поменяй здесь) ----
    private static final DamageType SLASH = DamageType.SLASHING;       // режущий
    private static final DamageType PIERCE = DamageType.PIERCING;      // колющий
    private static final DamageType BLUNT = DamageType.BLUDGEONING;    // дробящий

    // ---- Тайминг ----
    public static final int STAB_TICKS = 12;                            // 0.6 сек — втыкание
    public static final int PULL_TICKS = 14;                            // выдёргивание: 12 + 14 = 26 тиков = 1.3 сек
    public static final int TOTAL_ANIM_TICKS = STAB_TICKS + PULL_TICKS;
    public static final int COOLDOWN_TICKS = 120;
    private static final int SERVER_COOLDOWN_TICKS = 100;
    private static final int FADE_OUT_TICKS = 6;                        // плавный возврат позы после анимации
    private static final boolean ROOT_OWNER = true;                     // держать игрока на месте на время атаки

    // ---- Трещины и кристаллы ----
    private static final float MAX_RADIUS = 8.0F;
    private static final int RAYS_MIN = 3;
    private static final int RAYS_MAX = 6;
    private static final float CRACK_POINTS_PER_TICK = 2.4F;           // скорость бега трещины («молния»)
    private static final int CRYSTAL_LAG = 3;                           // кристалл растёт через N тиков после трещины
    private static final int GROW_TICKS = 4;
    private static final int SINK_TICKS = 6;
    private static final float RETRACT_TICKS_PER_BLOCK = 1.0F;          // скорость волны/ныряния
    private static final float MIN_CRYSTAL_DIST = 1.0F;
    private static final int MAX_CRYSTALS = 80;
    private static final float MIN_HEIGHT = 0.2F;                       // высота ближнего кристалла
    private static final float MAX_HEIGHT = 0.8F;                       // высота дальнего кристалла
    private static final float CLUSTER_MODEL_HEIGHT = 0.8F;             // визуальная высота ванильного cluster при scale=1

    // ---- Урон ----
    private static final int CONTACT_INTERVAL = 10;                     // раз в N тиков урон от кристаллов
    private static final float WAVE_DAMAGE = 8.0F;
    private static final double WAVE_RADIUS = MAX_RADIUS + 1.5D;
    private static final double WAVE_VERTICAL = 3.0D;
    private static final double WAVE_KNOCKBACK = 1.6D;

    private static final String CRYSTAL_TAG = "damagecore_amethyst_crystal";

    private static final Map<UUID, Long> SERVER_COOLDOWN = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, List<ServerAttack>> SERVER_ATTACKS = new ConcurrentHashMap<>();

    // =====================================================================
    // Общая геометрия трещины (одинаково считается на сервере и клиенте)
    // =====================================================================

    /** Данные одной ветки трещины для сети. xyz — точки относительно центра. */
    public record CrackData(float delay, float baseDist, float[] xyz) {}

    private static final class CrackPath {
        final float delay;
        final float[] x, y, z, dist;

        CrackPath(float delay, float baseDist, float[] xyz) {
            int n = xyz.length / 3;
            this.delay = delay;
            this.x = new float[n];
            this.y = new float[n];
            this.z = new float[n];
            this.dist = new float[n];
            for (int i = 0; i < n; i++) {
                x[i] = xyz[i * 3];
                y[i] = xyz[i * 3 + 1];
                z[i] = xyz[i * 3 + 2];
                if (i == 0) {
                    dist[i] = baseDist;
                } else {
                    float dx = x[i] - x[i - 1], dy = y[i] - y[i - 1], dz = z[i] - z[i - 1];
                    dist[i] = dist[i - 1] + Mth.sqrt(dx * dx + dy * dy + dz * dz);
                }
            }
        }

        int size() { return x.length; }

        /** Дробный индекс «головы» трещины — до куда она уже добежала. */
        float head(float a) {
            return Mth.clamp((a - delay) * CRACK_POINTS_PER_TICK, 0.0F, size() - 1);
        }

        /**
         * Дробный индекс «хвоста» — откуда линия уже погасла.
         * Линия гаснет в точке с запозданием SINK_TICKS после того, как в ней нырнул кристалл.
         */
        float tail(float a) {
            float d = (a - PULL_TICKS - SINK_TICKS) / RETRACT_TICKS_PER_BLOCK;
            int n = size();
            if (d <= dist[0]) return 0.0F;
            if (d >= dist[n - 1]) return n - 1;
            for (int i = 1; i < n; i++) {
                if (dist[i] >= d) {
                    float seg = dist[i] - dist[i - 1];
                    return i - 1 + (seg > 1.0E-5F ? (d - dist[i - 1]) / seg : 1.0F);
                }
            }
            return n - 1;
        }
    }

    // =====================================================================
    // Packets
    // =====================================================================

    /** Клиент → сервер: игрок начал атаку. */
    public record AmethystPunishmentStart() implements CustomPacketPayload {
        public static final AmethystPunishmentStart INSTANCE = new AmethystPunishmentStart();
        public static final Type<AmethystPunishmentStart> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "amethyst_punishment_start"));
        public static final StreamCodec<FriendlyByteBuf, AmethystPunishmentStart> STREAM_CODEC =
                StreamCodec.of((buf, packet) -> {}, buf -> INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Сервер → другие клиенты: проиграть анимацию. */
    public record AmethystPunishmentSync(int entityId) implements CustomPacketPayload {
        public static final Type<AmethystPunishmentSync> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "amethyst_punishment_sync"));
        public static final StreamCodec<FriendlyByteBuf, AmethystPunishmentSync> STREAM_CODEC =
                StreamCodec.of(
                        (buf, packet) -> buf.writeVarInt(packet.entityId()),
                        buf -> new AmethystPunishmentSync(buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Сервер → клиенты рядом: в момент удара в землю — форма трещин (для светящихся полос и эффектов). */
    public record AmethystCrackSync(int ownerId, double ox, double oy, double oz,
                                    List<CrackData> cracks) implements CustomPacketPayload {
        public static final Type<AmethystCrackSync> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(Damagecore_1_21_1_neo.MODID, "amethyst_punishment_crack_sync"));
        public static final StreamCodec<FriendlyByteBuf, AmethystCrackSync> STREAM_CODEC =
                StreamCodec.of(
                        (buf, p) -> {
                            buf.writeVarInt(p.ownerId());
                            buf.writeDouble(p.ox());
                            buf.writeDouble(p.oy());
                            buf.writeDouble(p.oz());
                            buf.writeVarInt(p.cracks().size());
                            for (CrackData c : p.cracks()) {
                                buf.writeFloat(c.delay());
                                buf.writeFloat(c.baseDist());
                                buf.writeVarInt(c.xyz().length / 3);
                                for (float f : c.xyz()) buf.writeFloat(f);
                            }
                        },
                        buf -> {
                            int owner = buf.readVarInt();
                            double ox = buf.readDouble(), oy = buf.readDouble(), oz = buf.readDouble();
                            int count = buf.readVarInt();
                            if (count < 0 || count > 128) throw new IllegalArgumentException("too many cracks");
                            List<CrackData> list = new ArrayList<>(count);
                            for (int i = 0; i < count; i++) {
                                float delay = buf.readFloat();
                                float base = buf.readFloat();
                                int n = buf.readVarInt();
                                if (n < 2 || n > 64) throw new IllegalArgumentException("bad crack size");
                                float[] xyz = new float[n * 3];
                                for (int k = 0; k < xyz.length; k++) xyz[k] = buf.readFloat();
                                list.add(new CrackData(delay, base, xyz));
                            }
                            return new AmethystCrackSync(owner, ox, oy, oz, list);
                        });
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // =====================================================================
    // Damage source
    // =====================================================================

    private static final class AmethystDamageSource extends TypedDamageSource {
        AmethystDamageSource(Holder<net.minecraft.world.damagesource.DamageType> vanillaType,
                             List<DamageType> damageCoreTypes, Entity attacker) {
            super(vanillaType, damageCoreTypes, attacker);
        }
        @Override public Entity getDirectEntity() { return null; }
        @Override public Vec3 getSourcePosition() {
            Entity attacker = getEntity();
            return attacker != null ? attacker.position() : null;
        }
    }

    private static void deal(ServerLevel level, LivingEntity target, Entity attacker,
                             Map<DamageType, Float> amounts) {
        var registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        var holder = registry.getHolderOrThrow(ModDamageTypes.TYPED_ATTACK);
        float total = 0.0F;
        for (var entry : amounts.entrySet()) {
            DamageContext.add(target, entry.getKey(), entry.getValue());
            total += entry.getValue();
        }
        target.hurt(new AmethystDamageSource(holder, new ArrayList<>(amounts.keySet()), attacker), total);
        DamageContext.clear(target);
    }

    // =====================================================================
    // Утилиты мира
    // =====================================================================

    /** Верх твёрдой земли в колонке около refY или null (вода/лава/обрыв — трещина тут не идёт). */
    private static Double groundY(Level level, int bx, double refY, int bz) {
        int startY = Mth.floor(refY) + 2;
        int minY = Mth.floor(refY) - 3;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = startY; y >= minY; y--) {
            pos.set(bx, y, bz);
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) return null;
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            BlockPos up = pos.above();
            if (!level.getBlockState(up).getCollisionShape(level, up).isEmpty()) continue;
            return y + shape.max(Direction.Axis.Y);
        }
        return null;
    }

    /** Извилистая трещина: абсолютные точки, первая — start, y = верх земли. */
    private static List<Vec3> walk(Level level, Vec3 start, double heading, double length, RandomSource rnd) {
        List<Vec3> pts = new ArrayList<>();
        pts.add(start);
        double dev = 0.0D, travelled = 0.0D;
        double x = start.x, z = start.z, lastY = start.y;
        while (travelled < length && pts.size() < 40) {
            dev += (rnd.nextDouble() - 0.5D) * 1.7D;             // угловатые изломы, как трещины в сухой земле
            dev *= 0.6D;                                         // тянет обратно к основному направлению
            if (rnd.nextInt(4) == 0) dev += (rnd.nextBoolean() ? 1.0D : -1.0D) * 0.9D;   // резкий излом
            double h = heading + dev;
            double step = 0.4D + rnd.nextDouble() * 0.4D;
            x += -Math.sin(h) * step;
            z += Math.cos(h) * step;
            travelled += step;
            Double gy = groundY(level, Mth.floor(x), lastY, Mth.floor(z));
            if (gy == null || Math.abs(gy - lastY) > 1.3D) break;
            lastY = gy;
            pts.add(new Vec3(x, gy, z));
        }
        return pts;
    }

    private static Quaternionf leanRotation(RandomSource rnd, double dirX, double dirZ) {
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4D) { dirX = 1.0D; dirZ = 0.0D; len = 1.0D; }
        dirX /= len;
        dirZ /= len;
        float lean = 0.12F + rnd.nextFloat() * 0.35F;
        if (rnd.nextInt(4) == 0) lean = -lean * 0.6F;            // изредка наклон внутрь
        return new Quaternionf()
                .rotationAxis(lean, (float) dirZ, 0.0F, (float) -dirX)
                .rotateY(rnd.nextFloat() * Mth.TWO_PI);
    }

    private static ListTag floats(float... v) {
        ListTag list = new ListTag();
        for (float f : v) list.add(FloatTag.valueOf(f));
        return list;
    }

    /**
     * Обновляет BlockDisplay: поворот + масштаб вокруг центра основания, сдвиг по Y и плавная интерполяция.
     * yOffset &lt; 0 — кристалл спрятан под землёй.
     */
    private static void applyDisplay(Display.BlockDisplay e, Quaternionf rot, float scale,
                                     float yOffset, int interpolation) {
        CompoundTag tag = e.saveWithoutId(new CompoundTag());
        tag.put("block_state", NbtUtils.writeBlockState(Blocks.AMETHYST_CLUSTER.defaultBlockState()));

        Vector3f c = rot.transform(new Vector3f(0.5F * scale, 0.0F, 0.5F * scale));
        CompoundTag t = new CompoundTag();
        t.put("left_rotation", floats(rot.x, rot.y, rot.z, rot.w));
        t.put("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        t.put("scale", floats(scale, scale, scale));
        t.put("translation", floats(-c.x, -c.y + yOffset, -c.z));
        tag.put("transformation", t);

        tag.putInt("interpolation_duration", interpolation);
        tag.putInt("start_interpolation", 0);

        CompoundTag brightness = new CompoundTag();      // слегка «светятся» даже в тени
        brightness.putInt("block", 11);
        brightness.putInt("sky", 11);
        tag.put("brightness", brightness);
        tag.putFloat("view_range", 1.5F);

        e.load(tag);
    }

    // =====================================================================
    // Server-side attack
    // =====================================================================

    private static final class Crystal {
        static final int HIDDEN = 0, GROWING = 1, UP = 2, SINKING = 3, GONE = 4;

        final Display.BlockDisplay entity;
        final Vec3 base;
        final Quaternionf rot;
        final float scale, height, frac, slash, pierce;
        final AABB box;
        final int growAt, sinkAt, index;
        int state = HIDDEN;
        int eruptAge = -1;

        Crystal(Display.BlockDisplay entity, Vec3 base, Quaternionf rot, float scale, float height,
                float frac, AABB box, int growAt, int sinkAt, int index, float slash, float pierce) {
            this.entity = entity;
            this.base = base;
            this.rot = rot;
            this.scale = scale;
            this.height = height;
            this.frac = frac;
            this.box = box;
            this.growAt = growAt;
            this.sinkAt = sinkAt;
            this.index = index;
            this.slash = slash;
            this.pierce = pierce;
        }
    }

    private static final class ServerAttack {
        final UUID ownerId;
        final List<Crystal> crystals = new ArrayList<>();
        final Set<Integer> waveHit = new HashSet<>();
        final Map<Integer, Integer> nextHit = new HashMap<>();
        Vec3 origin = Vec3.ZERO;
        int age;
        boolean impacted;

        ServerAttack(UUID ownerId) { this.ownerId = ownerId; }

        /** @return true, если атака ещё жива. */
        boolean tick(ServerLevel level) {
            age++;
            Player p = level.getPlayerByUUID(ownerId);
            if (!(p instanceof ServerPlayer owner) || !owner.isAlive()) {
                finish();
                return false;
            }
            if (age < STAB_TICKS) return true;

            if (!impacted) {
                impacted = true;
                impact(level, owner);
            }
            int a = age - STAB_TICKS;                       // тики после удара в землю

            if (a >= PULL_TICKS) wave(level, owner, a);

            boolean allGone = true;
            for (Crystal c : crystals) {
                updateCrystal(level, c, a);
                if (c.state != Crystal.GONE) allGone = false;
            }
            contactDamage(level, owner);

            if ((a > PULL_TICKS && allGone) || a > 400) {
                finish();
                return false;
            }
            return true;
        }

        void finish() {
            for (Crystal c : crystals) {
                if (c.state != Crystal.GONE) c.entity.discard();
                c.state = Crystal.GONE;
            }
        }

        // ---------------- удар в землю ----------------

        private void impact(ServerLevel level, ServerPlayer owner) {
            origin = owner.position();
            RandomSource rnd = level.random;

            Double oy = groundY(level, Mth.floor(origin.x), origin.y, Mth.floor(origin.z));
            Vec3 start = new Vec3(origin.x, oy != null ? oy : origin.y, origin.z);

            List<CrackData> sent = new ArrayList<>();
            int rays = RAYS_MIN + rnd.nextInt(RAYS_MAX - RAYS_MIN + 1);
            double base = rnd.nextDouble() * Math.PI * 2.0D;

            for (int i = 0; i < rays && crystals.size() < MAX_CRYSTALS; i++) {
                double angle = base + i * (Math.PI * 2.0D / rays) + (rnd.nextDouble() - 0.5D) * 0.5D;
                double length = MAX_RADIUS * (0.7D + 0.3D * rnd.nextDouble());
                List<Vec3> pts = walk(level, start, angle, length, rnd);
                if (pts.size() < 2) continue;

                CrackPath ray = addPath(level, sent, start, 0.0F, 0.0F, pts);

                // ответвления: много коротких боковых трещинок, как в сухой земле
                int n = pts.size();
                int branches = 0;
                for (int idx = 2; idx < n - 1 && branches < 6 && sent.size() < 110; idx++) {
                    if (rnd.nextFloat() > 0.28F) continue;
                    Vec3 a0 = pts.get(idx), a1 = pts.get(idx + 1);
                    double heading = Math.atan2(-(a1.x - a0.x), a1.z - a0.z)
                            + (rnd.nextBoolean() ? 1.0D : -1.0D) * (0.7D + rnd.nextDouble() * 0.9D);
                    List<Vec3> bp = walk(level, a0, heading, 0.9D + rnd.nextDouble() * 1.8D, rnd);
                    if (bp.size() < 2) continue;
                    addPath(level, sent, start, ray.delay + idx / CRACK_POINTS_PER_TICK, ray.dist[idx], bp);
                    branches++;
                }
            }

            PacketDistributor.sendToPlayersNear(level, null, origin.x, origin.y, origin.z, 96.0D,
                    new AmethystCrackSync(owner.getId(), origin.x, start.y, origin.z, sent));
        }

        /** Регистрирует ветку трещины и создаёт для неё (скрытые под землёй) кристаллы. */
        private CrackPath addPath(ServerLevel level, List<CrackData> out, Vec3 start,
                                  float delay, float baseDist, List<Vec3> pts) {
            RandomSource rnd = level.random;
            int n = pts.size();
            float[] xyz = new float[n * 3];
            for (int i = 0; i < n; i++) {
                Vec3 p = pts.get(i);
                xyz[i * 3] = (float) (p.x - start.x);
                xyz[i * 3 + 1] = (float) (p.y - start.y);
                xyz[i * 3 + 2] = (float) (p.z - start.z);
            }
            out.add(new CrackData(delay, baseDist, xyz));
            CrackPath path = new CrackPath(delay, baseDist, xyz);

            for (int i = 1; i < n && crystals.size() < MAX_CRYSTALS; i++) {
                if (path.dist[i] < MIN_CRYSTAL_DIST) continue;
                boolean branch = baseDist > 0.0F;
                if (branch ? (i != n - 1 || rnd.nextBoolean()) : (i % 2 != 0)) continue;

                Vec3 p = pts.get(i), q = pts.get(i - 1);
                double dx = p.x - q.x, dz = p.z - q.z;
                double len = Math.sqrt(dx * dx + dz * dz);
                double nx = len > 1.0E-4D ? -dz / len : 0.0D;
                double nz = len > 1.0E-4D ? dx / len : 0.0D;
                double off = (rnd.nextDouble() - 0.5D) * 0.5D;
                double cx = p.x + nx * off, cz = p.z + nz * off;

                float frac = Mth.clamp(path.dist[i] / MAX_RADIUS, 0.0F, 1.0F);
                float height = Mth.lerp(frac, MIN_HEIGHT, MAX_HEIGHT) * (0.85F + rnd.nextFloat() * 0.3F);
                float scale = height / CLUSTER_MODEL_HEIGHT;
                Quaternionf rot = leanRotation(rnd, dx, dz);

                int growAt = (int) Math.ceil(delay + i / CRACK_POINTS_PER_TICK) + CRYSTAL_LAG;
                int sinkAt = (int) Math.ceil(PULL_TICKS + path.dist[i] * RETRACT_TICKS_PER_BLOCK);

                Display.BlockDisplay e = EntityType.BLOCK_DISPLAY.create(level);
                if (e == null) continue;
                e.setPos(cx, p.y, cz);
                e.addTag(CRYSTAL_TAG);
                e.setInvulnerable(true);
                applyDisplay(e, rot, scale, -(height + 0.2F), 0);       // спрятан под землёй
                level.addFreshEntity(e);

                double hw = 0.25D + 0.12D * height;
                AABB box = new AABB(cx - hw, p.y - 0.1D, cz - hw, cx + hw, p.y + height * 0.9D, cz + hw);
                crystals.add(new Crystal(e, new Vec3(cx, p.y, cz), rot, scale, height, frac, box,
                        growAt, sinkAt, crystals.size(),
                        Mth.lerp(frac, 1.0F, 2.5F), Mth.lerp(frac, 0.5F, 2.0F)));
            }
            return path;
        }

        // ---------------- жизненный цикл кристалла ----------------

        private void updateCrystal(ServerLevel level, Crystal c, int a) {
            if (c.state == Crystal.HIDDEN && a >= c.growAt) {
                c.state = Crystal.GROWING;
                c.eruptAge = age;
                applyDisplay(c.entity, c.rot, c.scale, -0.05F, GROW_TICKS);

                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.AMETHYST_BLOCK.defaultBlockState()),
                        c.base.x, c.base.y + 0.1D, c.base.z, 4 + (int) (c.frac * 8.0F),
                        0.25D, 0.1D, 0.25D, 0.05D);
                if (c.index % 2 == 0) {
                    level.playSound(null, c.base.x, c.base.y, c.base.z, SoundEvents.AMETHYST_CLUSTER_PLACE,
                            SoundSource.PLAYERS, 0.6F, 0.7F + (1.0F - c.frac) * 0.5F);
                }
            }
            if (c.state == Crystal.GROWING && a >= c.growAt + GROW_TICKS) {
                c.state = Crystal.UP;
            }
            if ((c.state == Crystal.GROWING || c.state == Crystal.UP) && a >= c.sinkAt) {
                c.state = Crystal.SINKING;
                applyDisplay(c.entity, c.rot, c.scale, -(c.height + 0.2F), SINK_TICKS);
                if (c.index % 3 == 0) {
                    level.playSound(null, c.base.x, c.base.y, c.base.z, SoundEvents.AMETHYST_CLUSTER_BREAK,
                            SoundSource.PLAYERS, 0.5F, 0.8F);
                }
            }
            if (c.state == Crystal.SINKING && a >= c.sinkAt + SINK_TICKS) {
                c.entity.discard();
                c.state = Crystal.GONE;
            }
        }

        // ---------------- урон кристаллов (режущий + колющий) ----------------

        private void contactDamage(ServerLevel level, ServerPlayer owner) {
            if (crystals.isEmpty()) return;
            AABB area = new AABB(origin, origin).inflate(MAX_RADIUS + 2.0D, MAX_HEIGHT + 2.0D, MAX_RADIUS + 2.0D);
            List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, area,
                    e -> e != owner && e.isAlive());

            for (LivingEntity t : targets) {
                AABB tb = t.getBoundingBox();
                for (Crystal c : crystals) {
                    if (c.state != Crystal.GROWING && c.state != Crystal.UP) continue;
                    if (!c.box.intersects(tb)) continue;

                    if (c.eruptAge == age) {                // кристалл только что вырвался из земли — подбрасывает
                        Vec3 v = t.getDeltaMovement();
                        t.setDeltaMovement(v.x, Math.max(v.y, 0.4D + 0.3D * c.frac), v.z);
                        t.hurtMarked = true;
                    }
                    Integer next = nextHit.get(t.getId());
                    if (next == null || age >= next) {
                        deal(level, t, owner, Map.of(SLASH, c.slash, PIERCE, c.pierce));
                        nextHit.put(t.getId(), age + CONTACT_INTERVAL);
                    }
                    break;
                }
            }
        }

        // ---------------- ударная волна (дробящий) ----------------

        private void wave(ServerLevel level, ServerPlayer owner, int a) {
            float front = (a - PULL_TICKS + 1) / RETRACT_TICKS_PER_BLOCK;     // радиус фронта волны
            if (front - 1.0F > WAVE_RADIUS) return;

            AABB area = new AABB(origin, origin).inflate(WAVE_RADIUS, WAVE_VERTICAL, WAVE_RADIUS);
            List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, area,
                    e -> e != owner && e.isAlive());

            for (LivingEntity t : targets) {
                double dx = t.getX() - origin.x, dz = t.getZ() - origin.z;
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > front || d > WAVE_RADIUS) continue;
                if (!waveHit.add(t.getId())) continue;

                float falloff = (float) (1.0D - 0.5D * d / WAVE_RADIUS);
                deal(level, t, owner, Map.of(BLUNT, WAVE_DAMAGE * falloff));

                double nx = d > 1.0E-3D ? dx / d : 0.0D;
                double nz = d > 1.0E-3D ? dz / d : 1.0D;
                double res = 1.0D - Mth.clamp(t.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0D, 1.0D);
                double str = WAVE_KNOCKBACK * falloff * res;
                t.setDeltaMovement(nx * str, (0.45D + 0.2D * falloff) * res, nz * str);
                t.hurtMarked = true;
            }
        }
    }

    private static boolean hasActiveAttack(ServerLevel level, UUID owner) {
        List<ServerAttack> list = SERVER_ATTACKS.get(level.dimension());
        if (list == null) return false;
        for (ServerAttack at : list) if (at.ownerId.equals(owner)) return true;
        return false;
    }

    // =====================================================================
    // Network
    // =====================================================================

    @EventBusSubscriber(modid = Damagecore_1_21_1_neo.MODID)
    public static final class Network {
        @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
            PayloadRegistrar registrar = event.registrar("1");
            registrar.playToServer(AmethystPunishmentStart.TYPE, AmethystPunishmentStart.STREAM_CODEC, Network::handleStart);
            registrar.playToClient(AmethystPunishmentSync.TYPE, AmethystPunishmentSync.STREAM_CODEC, Network::handleSync);
            registrar.playToClient(AmethystCrackSync.TYPE, AmethystCrackSync.STREAM_CODEC, Network::handleCrackSync);
        }

        @SubscribeEvent public static void onServerTick(ServerTickEvent.Post event) {
            MinecraftServer server = event.getServer();
            for (ServerLevel level : server.getAllLevels()) {
                List<ServerAttack> attacks = SERVER_ATTACKS.get(level.dimension());
                if (attacks == null || attacks.isEmpty()) continue;
                attacks.removeIf(at -> !at.tick(level));
            }
        }

        @SubscribeEvent public static void onServerStopping(ServerStoppingEvent event) {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                List<ServerAttack> attacks = SERVER_ATTACKS.remove(level.dimension());
                if (attacks != null) attacks.forEach(ServerAttack::finish);
            }
        }

        /** Страховка: кристаллы, сохранившиеся на диске после аварийного выключения сервера, не загружаем. */
        @SubscribeEvent public static void onEntityJoin(EntityJoinLevelEvent event) {
            if (event.getLevel().isClientSide()) return;
            if (event.loadedFromDisk() && event.getEntity().getTags().contains(CRYSTAL_TAG)) {
                event.setCanceled(true);
            }
        }

        private static void handleStart(AmethystPunishmentStart payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) return;
                if (!player.isAlive() || player.isSpectator()) return;
                ItemStack stack = player.getMainHandItem();
                if (stack.isEmpty() || !HigherEnchants.has(stack, HigherEnchant.AMETHYST_PUNISHMENT)) return;

                ServerLevel level = player.serverLevel();
                long now = level.getGameTime();
                Long until = SERVER_COOLDOWN.get(player.getUUID());
                if (until != null && now < until) return;
                if (hasActiveAttack(level, player.getUUID())) return;
                SERVER_COOLDOWN.put(player.getUUID(), now + SERVER_COOLDOWN_TICKS);

                SERVER_ATTACKS.computeIfAbsent(level.dimension(), k -> new ArrayList<>())
                        .add(new ServerAttack(player.getUUID()));


                AmethystPunishmentSync sync = new AmethystPunishmentSync(player.getId());
                for (ServerPlayer other : level.players()) {
                    if (other != player) PacketDistributor.sendToPlayer(other, sync);
                }
            });
        }

        private static void handleSync(AmethystPunishmentSync payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (FMLEnvironment.dist != Dist.CLIENT) return;
                Client.handleSync(payload);
            });
        }

        private static void handleCrackSync(AmethystCrackSync payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (FMLEnvironment.dist != Dist.CLIENT) return;
                Client.handleCrackSync(payload);
            });
        }
    }

    // =====================================================================
    // Client
    // =====================================================================

    @EventBusSubscriber(modid = Damagecore_1_21_1_neo.MODID, value = Dist.CLIENT)
    public static final class Client {
        private static final Map<Integer, PunishState> ACTIVE = new HashMap<>();
        private static final List<ClientCrack> CRACKS = new ArrayList<>();
        private static final String[] ROTATABLE_BONES = {
                "body", "right_arm", "left_arm", "right_leg", "left_leg", "head", "torso",
                "right_item", "left_item"
        };

        // слои светящейся полосы: {полуширина, R, G, B, alpha}
        // Убрали белый цвет, сделали более глубокий фиолетовый
        // слои светящейся полосы: {полуширина, R, G, B, alpha}
        private static final float[][] RIBBON_LAYERS = {
                {0.16F, 160, 100, 255, 80},   // Мягкое, но яркое сияние по краям
                {0.10F, 210, 160, 255, 180},  // Яркий лавандовый средний слой
                {0.05F, 255, 230, 255, 255}   // Ядро: практически белый (с розовым оттенком)
        };
        // Тёмная щель стала заметно светлее (насыщенный фиолетовый вместо чёрного)
        private static final float DARK_HALF_WIDTH = 0.14F;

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
            if (stack.isEmpty() || !HigherEnchants.has(stack, HigherEnchant.AMETHYST_PUNISHMENT)) return;
            if (player.getCooldowns().isOnCooldown(stack.getItem())) return;
            if (ACTIVE.containsKey(player.getId())) return;
            if (ManaBarElement.getMana() < ManaBarElement.AMETHYST_PUNISHMENT_COST) return;
            PlayerAnimationController controller = controller(player);
            if (controller == null) return;

            if (!ManaBarElement.consumeMana(ManaBarElement.AMETHYST_PUNISHMENT_COST)) return;

            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);

            controller.triggerAnimation(PUNISH_ANIMATION);
            ACTIVE.put(player.getId(), new PunishState(player));
            player.getCooldowns().addCooldown(stack.getItem(), COOLDOWN_TICKS);
            PacketDistributor.sendToServer(AmethystPunishmentStart.INSTANCE);
        }

        @SubscribeEvent public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || minecraft.player == null) {
                ACTIVE.clear();
                CRACKS.clear();
                return;
            }
            if (minecraft.isPaused()) return;

            // ---- Анимации ----
            Iterator<Map.Entry<Integer, PunishState>> it = ACTIVE.entrySet().iterator();
            while (it.hasNext()) {
                PunishState state = it.next().getValue();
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
                boolean animDone = tick >= length(PUNISH_ANIMATION) - 0.5F;

                // завершаем по таймеру, не дожидаясь контроллера: поза не должна зависать дольше анимации
                if (animDone || state.age >= TOTAL_ANIM_TICKS) {
                    fadeOut(controller);
                    it.remove();
                }
            }

            // ---- Трещины / эффекты ----
            Level level = minecraft.level;
            CRACKS.removeIf(c -> !c.tick(level));
        }

        // -------------------------------------------------------------
        // Рендер светящихся трещин
        // -------------------------------------------------------------

        @SubscribeEvent public static void onRenderLevel(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
            if (CRACKS.isEmpty()) return;

            Minecraft mc = Minecraft.getInstance();
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            Vec3 cam = event.getCamera().getPosition();
            PoseStack ps = event.getPoseStack();
            MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
            ps.pushPose();
            ps.translate(-cam.x, -cam.y, -cam.z);
            Matrix4f m = ps.last().pose();

            // Два прохода: BufferSource держит открытым только ОДИН буфер за раз,
            // поэтому сначала целиком рисуем тёмную щель, закрываем её, и только потом — свечение.
            for (int pass = 0; pass < 2; pass++) {
                boolean darkPass = pass == 0;
                RenderType type = darkPass ? RenderType.debugQuads() : RenderType.lightning();
                VertexConsumer vc = buffers.getBuffer(type);

                for (ClientCrack crack : CRACKS) {
                    float a = crack.age + partial;
                    int pathIndex = 0;
                    for (CrackPath path : crack.paths) {
                        pathIndex++;
                        float head = path.head(a);
                        float tail = path.tail(a);
                        if (tail >= head) continue;

                        float thin = path.dist[0] > 0.01F ? 0.65F : 1.0F;     // ответвления тоньше
                        int n = path.size();
                        for (int i = (int) tail; i < n - 1 && i < head; i++) {
                            float t0 = Math.max(tail - i, 0.0F);
                            float t1 = Math.min(head - i, 1.0F);
                            if (t1 <= t0) continue;

                            float ax = (float) crack.origin.x + Mth.lerp(t0, path.x[i], path.x[i + 1]);
                            float ay = (float) crack.origin.y + Mth.lerp(t0, path.y[i], path.y[i + 1]);
                            float az = (float) crack.origin.z + Mth.lerp(t0, path.z[i], path.z[i + 1]);
                            float bx = (float) crack.origin.x + Mth.lerp(t1, path.x[i], path.x[i + 1]);
                            float by = (float) crack.origin.y + Mth.lerp(t1, path.y[i], path.y[i + 1]);
                            float bz = (float) crack.origin.z + Mth.lerp(t1, path.z[i], path.z[i + 1]);

                            // трещина широкая у центра и сходит на нет к краю
                            float dMid = Mth.lerp((t0 + t1) * 0.5F, path.dist[i], path.dist[i + 1]);
                            float taper = (0.3F + 0.7F * (1.0F - Mth.clamp(dMid / MAX_RADIUS, 0.0F, 1.0F))) * thin;


                            if (darkPass) {
                                ribbon(vc, m, ax, ay + 0.03F, az, bx, by + 0.03F, bz,
                                        DARK_HALF_WIDTH * taper, 100, 50, 150, 230);
                            } else {
                                float flicker = 0.9F + 0.1F * Mth.sin(a * 1.3F + i * 1.7F + pathIndex * 0.5F);
                                for (float[] layer : RIBBON_LAYERS) {
                                    ribbon(vc, m, ax, ay + 0.045F, az, bx, by + 0.045F, bz, layer[0] * taper,
                                            (int) layer[1], (int) layer[2], (int) layer[3], (int) (layer[4] * flicker));
                                }
                            }
                        }
                    }
                }
                buffers.endBatch(type);
            }

            ps.popPose();
        }

        private static void ribbon(VertexConsumer vc, Matrix4f m,
                                   float ax, float ay, float az, float bx, float by, float bz,
                                   float w, int r, int g, int b, int al) {
            float dx = bx - ax, dz = bz - az;
            float len = Mth.sqrt(dx * dx + dz * dz);
            if (len < 1.0E-4F) return;
            float ux = dx / len, uz = dz / len;
            float ext = w * 0.7F;
            ax -= ux * ext; az -= uz * ext;
            bx += ux * ext; bz += uz * ext;
            float nx = -uz * w, nz = ux * w;

            // двусторонний квад (на случай отсечения граней)
            vertex(vc, m, ax + nx, ay, az + nz, r, g, b, al);
            vertex(vc, m, ax - nx, ay, az - nz, r, g, b, al);
            vertex(vc, m, bx - nx, by, bz - nz, r, g, b, al);
            vertex(vc, m, bx + nx, by, bz + nz, r, g, b, al);

            vertex(vc, m, bx + nx, by, bz + nz, r, g, b, al);
            vertex(vc, m, bx - nx, by, bz - nz, r, g, b, al);
            vertex(vc, m, ax - nx, ay, az - nz, r, g, b, al);
            vertex(vc, m, ax + nx, ay, az + nz, r, g, b, al);
        }

        private static void vertex(VertexConsumer vc, Matrix4f m, float x, float y, float z,
                                   int r, int g, int b, int a) {
            vc.addVertex(m, x, y, z).setColor(r, g, b, a);
        }

        // -------------------------------------------------------------
        // Sync handlers
        // -------------------------------------------------------------

        public static void handleSync(AmethystPunishmentSync payload) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || minecraft.player == null) return;
            Entity entity = minecraft.level.getEntity(payload.entityId());
            if (!(entity instanceof AbstractClientPlayer player)) return;
            if (player == minecraft.player) return;
            if (ACTIVE.containsKey(player.getId())) return;

            PlayerAnimationController controller = controller(player);
            if (controller == null) return;

            controller.triggerAnimation(PUNISH_ANIMATION);
            ACTIVE.put(player.getId(), new PunishState(player));
        }

        public static void handleCrackSync(AmethystCrackSync payload) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || minecraft.player == null) return;

            List<CrackPath> paths = new ArrayList<>();
            for (CrackData c : payload.cracks()) {
                paths.add(new CrackPath(c.delay(), c.baseDist(), c.xyz()));
            }
            CRACKS.add(new ClientCrack(new Vec3(payload.ox(), payload.oy(), payload.oz()), paths));
        }

        // -------------------------------------------------------------
        // Утилиты
        // -------------------------------------------------------------

        private static PlayerAnimationController controller(AbstractClientPlayer player) {
            var layer = PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER_ID);
            return layer instanceof PlayerAnimationController c ? c : null;
        }

        private static float length(ResourceLocation id) {
            Animation a = PlayerAnimResources.getAnimation(id);
            return a != null ? a.length() : (float) TOTAL_ANIM_TICKS;
        }

        private static void fadeOut(PlayerAnimationController controller) {
            for (String boneName : ROTATABLE_BONES) {
                AdvancedPlayerAnimBone bone = controller.getBone(boneName);
                if (bone == null) continue;
                bone.setRotX(wrapRadians(bone.getRotX()));
                bone.setRotY(wrapRadians(bone.getRotY()));
                bone.setRotZ(wrapRadians(bone.getRotZ()));
            }
            RawAnimation wait = RawAnimation.begin().thenWait(FADE_OUT_TICKS);
            controller.replaceAnimationWithFade(
                    AbstractFadeModifier.standardFadeIn(FADE_OUT_TICKS, EasingType.EASE_IN_OUT_SINE), wait);
        }

        private static float wrapRadians(float r) {
            float tp = (float) (Math.PI * 2.0D);
            float v = r % tp;
            if (v >= Math.PI) v -= tp;
            else if (v < -Math.PI) v += tp;
            return v;
        }

        private static final class PunishState {
            final AbstractClientPlayer player;
            int age;
            PunishState(AbstractClientPlayer player) { this.player = player; }
        }

        /** Клиентское представление атаки: трещины + звуки + частицы ударной волны. age = тики после удара в землю. */
        private static final class ClientCrack {
            final Vec3 origin;
            final List<CrackPath> paths;
            final float maxDist;
            final int endAge;
            int age;

            ClientCrack(Vec3 origin, List<CrackPath> paths) {
                this.origin = origin;
                this.paths = paths;
                float max = 0.0F;
                for (CrackPath p : paths) max = Math.max(max, p.dist[p.size() - 1]);
                this.maxDist = max;
                this.endAge = PULL_TICKS + (int) Math.ceil(max * RETRACT_TICKS_PER_BLOCK) + SINK_TICKS + 3;
            }

            /** @return true, пока эффект жив. */
            boolean tick(Level level) {
                if (age == 0) {
                    level.playLocalSound(origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_BREAK,
                            SoundSource.PLAYERS, 1.3F, 0.5F, false);
                    level.playLocalSound(origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_RESONATE,
                            SoundSource.PLAYERS, 1.0F, 0.6F, false);
                    puff(level);
                }
                if (age == PULL_TICKS) {
                     level.playLocalSound(origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_CHIME,
                            SoundSource.PLAYERS, 1.2F, 0.7F, false);
                }
                if (age >= PULL_TICKS) {
                    float front = (age - PULL_TICKS + 1) / RETRACT_TICKS_PER_BLOCK;
                    if (front <= maxDist + 1.0F) ring(level, front);
                }
                age++;
                return age <= endAge;
            }

            private void puff(Level level) {
                var random = level.getRandom();

                // Берем блок прямо под ногами, чтобы поднять "родную" землю
                BlockPos below = BlockPos.containing(origin.x, origin.y - 0.2D, origin.z);
                BlockState ground = level.getBlockState(below);
                if (ground.isAir()) ground = Blocks.DIRT.defaultBlockState();

                // 1. Облако пыли в момент удара
                for (int i = 0; i < 30; i++) {
                    double ang = random.nextDouble() * Math.PI * 2.0D;
                    double r = random.nextDouble() * 1.5D;
                    level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground),
                            origin.x + Math.cos(ang) * r, origin.y + 0.2D, origin.z + Math.sin(ang) * r,
                            Math.cos(ang) * 0.1D, 0.15D + random.nextDouble() * 0.2D, Math.sin(ang) * 0.1D);
                }
                // 2. Лёгкая аметистовая пыль (чтобы оставить связь с магией)
                var dust = new DustParticleOptions(new Vector3f(0.62F, 0.35F, 0.95F), 1.4F);
                for (int i = 0; i < 12; i++) {
                    double ang = random.nextDouble() * Math.PI * 2.0D;
                    double r = random.nextDouble() * 1.0D;
                    level.addParticle(dust, origin.x + Math.cos(ang) * r, origin.y + 0.3D,
                            origin.z + Math.sin(ang) * r, 0.0D, 0.0D, 0.0D);
                }
            }

            /** Кольцо пыли на фронте ударной волны. */
            private void ring(Level level, float radius) {
                var random = level.getRandom();
                int count = Math.min(80, Math.max(12, (int) (radius * 12.0F)));

                for (int i = 0; i < count; i++) {
                    double ang = (i + random.nextDouble()) / count * Math.PI * 2.0D;
                    double x = origin.x + Math.cos(ang) * radius;
                    double z = origin.z + Math.sin(ang) * radius;

                    // Проверяем блок под конкретной точкой кольца, чтобы пыль была правильной (трава, песок, камень)
                    BlockPos below = BlockPos.containing(x, origin.y - 0.2D, z);
                    BlockState ground = level.getBlockState(below);
                    if (ground.isAir() || !ground.getFluidState().isEmpty()) ground = Blocks.DIRT.defaultBlockState();

                    // Высота появления: чуть выше поверхности, чтобы не уходило под текстуры
                    double y = origin.y + 0.15D + random.nextDouble() * 0.2D;

                    // Основные комья земли/песка
                    level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground),
                            x, y, z,
                            Math.cos(ang) * 0.3D, 0.15D + random.nextDouble() * 0.15D, Math.sin(ang) * 0.3D);

                    // Дополнительные мелкие частицы пыли (чтобы было ощущение взрыва)
                    if (i % 2 == 0) {
                        level.addParticle(ParticleTypes.CLOUD, x, y, z,
                                Math.cos(ang) * 0.15D, 0.05D, Math.sin(ang) * 0.15D);
                    }
                    if (i % 4 == 0) {
                        level.addParticle(ParticleTypes.POOF, x, y, z,
                                Math.cos(ang) * 0.1D, 0.02D, Math.sin(ang) * 0.1D);
                    }
                }
            }

        }
    }
}