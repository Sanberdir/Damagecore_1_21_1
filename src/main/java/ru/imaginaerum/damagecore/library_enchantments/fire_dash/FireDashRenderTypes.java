package ru.imaginaerum.damagecore.library_enchantments.fire_dash;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Наследуемся от RenderType только ради доступа к protected-константам RenderStateShard. */
public final class FireDashRenderTypes extends RenderType {
    private FireDashRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                                boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, format, mode, size, affectsCrumbling, sortOnUpload, setup, clear);
    }

    private static final ResourceLocation WHITE =
            ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    /** Отсекаем ПЕРЕДНИЕ грани: остаётся только задняя сторона раздутой модели, то есть кромка вокруг силуэта. */
    private static final RenderStateShard.LayeringStateShard FRONT_CULL = new RenderStateShard.LayeringStateShard(
            "fire_dash_front_cull",
            () -> {
                RenderSystem.enableCull();
                GL11.glCullFace(GL11.GL_FRONT);
            },
            () -> GL11.glCullFace(GL11.GL_BACK));

    /** Свечение по силуэту тела: аддитивное, без записи глубины. */
    private static final RenderType BODY_GLOW = create(
            "fire_dash_body_glow",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            1536, true, true,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                    .setTextureState(new TextureStateShard(WHITE, false, false))
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setCullState(CULL)
                    .setLayeringState(FRONT_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOverlayState(OVERLAY)
                    .createCompositeState(false));

    /** Свечение предмета: текстура атласа, аддитивное, без отсечения граней. */
    private static final RenderType ITEM_GLOW = create(
            "fire_dash_item_glow",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            1536, true, true,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                    .setTextureState(new TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOverlayState(OVERLAY)
                    .createCompositeState(false));

    public static RenderType bodyGlow() {
        return BODY_GLOW;
    }

    public static RenderType itemGlow() {
        return ITEM_GLOW;
    }
}