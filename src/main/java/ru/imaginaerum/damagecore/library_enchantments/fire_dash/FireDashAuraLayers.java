package ru.imaginaerum.damagecore.library_enchantments.fire_dash;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import ru.imaginaerum.damagecore.Damagecore_1_21_1_neo;

@EventBusSubscriber(modid = Damagecore_1_21_1_neo.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FireDashAuraLayers {

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            var renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new BodyGlowLayer(playerRenderer));
                playerRenderer.addLayer(new SwordGlowLayer(playerRenderer,
                        Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer()));
            }
        }
    }

    private static int argb(int a, int r, int g, int b) {
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Плавный контур: модель раздувается по сглаженным нормалям, слои с мягким затуханием. */
    private static final class BodyGlowLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        private static final int LAYERS = 16;
        private static final float STEP = 0.02F;   // общая толщина ~0.32 блока

        BodyGlowLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffer, int light, AbstractClientPlayer player,
                           float limbSwing, float limbSwingAmount, float partialTick,
                           float ageInTicks, float netHeadYaw, float headPitch) {
            if (player.isInvisible() || !HigherEnchantFireDash.Client.isDashActive(player)) return;

            // один раз собираем вершины модели в текущей позе
            QuadCollector collector = new QuadCollector();
            getParentModel().renderToBuffer(pose, collector, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            collector.smooth();

            VertexConsumer out = buffer.getBuffer(FireDashRenderTypes.bodyGlow());
            for (int i = 0; i < LAYERS; i++) {
                float t = i / (float) (LAYERS - 1);
                int g = (int) (225 - 185 * t);
                int b = (int) (110 * (1.0F - t) * (1.0F - t));
                int a = (int) (70 * Math.pow(1.0F - t, 1.4F)) + 6;
                collector.emit(out, STEP * (i + 1), argb(a, 255, g, b));
            }
        }
    }

    /** Запоминает вершины модели, считает сглаженные нормали и выдаёт раздутую копию. */
    private static final class QuadCollector implements VertexConsumer {
        private final java.util.List<float[]> verts = new java.util.ArrayList<>();
        private final java.util.Map<Long, float[]> normalSums = new java.util.HashMap<>();

        private static long key(float x, float y, float z) {
            long ix = Math.round(x * 500.0F) & 0x1FFFFFL;
            long iy = Math.round(y * 500.0F) & 0x1FFFFFL;
            long iz = Math.round(z * 500.0F) & 0x1FFFFFL;
            return (ix << 42) | (iy << 21) | iz;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v,
                              int overlay, int light, float nx, float ny, float nz) {
            verts.add(new float[]{x, y, z, u, v, nx, ny, nz});
            float[] sum = normalSums.computeIfAbsent(key(x, y, z), k -> new float[3]);
            sum[0] += nx; sum[1] += ny; sum[2] += nz;
        }

        /** Нормализуем суммы нормалей. */
        void smooth() {
            for (float[] s : normalSums.values()) {
                float len = (float) Math.sqrt(s[0] * s[0] + s[1] * s[1] + s[2] * s[2]);
                if (len > 1.0E-4F) { s[0] /= len; s[1] /= len; s[2] /= len; }
            }
        }

        void emit(VertexConsumer out, float thickness, int color) {
            for (float[] v : verts) {
                float[] d = normalSums.get(key(v[0], v[1], v[2]));
                float dx = d[0], dy = d[1], dz = d[2];
                if (dx == 0 && dy == 0 && dz == 0) { dx = v[5]; dy = v[6]; dz = v[7]; }
                out.addVertex(v[0] + dx * thickness, v[1] + dy * thickness, v[2] + dz * thickness,
                        color, v[3], v[4], OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT,
                        v[5], v[6], v[7]);
            }
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    /** Свечение вокруг предмета в основной руке. */
    private static final class SwordGlowLayer extends ItemInHandLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        private static final float[] SCALES = {1.15F, 1.35F, 1.60F, 1.90F};
        private static final int[] ALPHAS = {130, 90, 55, 30};

        private final ItemInHandRenderer itemRenderer;

        SwordGlowLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                       ItemInHandRenderer itemRenderer) {
            super(parent, itemRenderer);
            this.itemRenderer = itemRenderer;
        }

        @Override
        protected void renderArmWithItem(LivingEntity entity, ItemStack stack, ItemDisplayContext context,
                                         HumanoidArm arm, PoseStack pose, MultiBufferSource buffer, int light) {
            if (!(entity instanceof AbstractClientPlayer player)) return;
            if (arm != player.getMainArm()) return;
            if (!HigherEnchantFireDash.Client.isDashActive(player)) return;

            boolean left = arm == HumanoidArm.LEFT;

            for (int i = 0; i < SCALES.length; i++) {
                final int a = ALPHAS[i];
                final int g = 170 - i * 40;
                MultiBufferSource glow = type -> new TintConsumer(
                        buffer.getBuffer(FireDashRenderTypes.itemGlow()), 255, g, 30, a);

                float s = SCALES[i];
                pose.pushPose();
                // те же трансформации, что в ванильном ItemInHandLayer
                getParentModel().translateToHand(arm, pose);
                pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
                pose.mulPose(Axis.YP.rotationDegrees(180.0F));
                pose.translate((left ? -1 : 1) / 16.0F, 0.125F, -0.625F);
                pose.scale(s, s, s);
                itemRenderer.renderItem(entity, stack, context, left, pose, glow, LightTexture.FULL_BRIGHT);
                pose.popPose();
            }
        }
    }

    /** Подменяет цвет вершин, остальное делегирует. */
    private record TintConsumer(VertexConsumer delegate, int r, int g, int b, int a) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { delegate.addVertex(x, y, z); return this; }
        @Override public VertexConsumer setColor(int r0, int g0, int b0, int a0) { delegate.setColor(r, g, b, a); return this; }
        @Override public VertexConsumer setUv(float u, float v) { delegate.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { delegate.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { delegate.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { delegate.setNormal(x, y, z); return this; }
    }
}