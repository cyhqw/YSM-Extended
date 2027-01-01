package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class CustomEntityTranslucentRenderType extends RenderType {

    private static final Map<ResourceLocation, CustomEntityTranslucentRenderType> CACHE = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, RenderType> OPAQUE_CACHE = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, RenderType> TRANSPARENT_CACHE = new ConcurrentHashMap<>();

    public static void release(ResourceLocation texture) {
        CACHE.remove(texture);
        OPAQUE_CACHE.remove(texture);
        TRANSPARENT_CACHE.remove(texture);
    }

    public static final ResourceLocation OPAQUE_SHADER = ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "model_opaque");
    public static final ResourceLocation TRANSPARENT_SHADER = ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "model_transparent");

    @Nullable private static ShaderInstance opaqueShader;
    @Nullable private static ShaderInstance transparentShader;

    private final boolean useBlend;

    private final Optional<RenderType> renderType;
    private final ResourceLocation texture;

    private CustomEntityTranslucentRenderType(ResourceLocation resourceLocation) {
        this(resourceLocation, RenderType.entityTranslucent(resourceLocation));
    }

    private CustomEntityTranslucentRenderType(ResourceLocation texture, RenderType renderType) {
        super("entity_translucent_ysm", renderType.format(), renderType.mode(), renderType.bufferSize(), renderType.affectsCrumbling(), false, renderType::setupRenderState, renderType::clearRenderState);
        this.useBlend = renderType.isOutline();
        this.renderType = renderType.outline();
        this.texture = texture;
    }

    public boolean isOutline() {
        return this.useBlend;
    }

    @NotNull
    public Optional<RenderType> outline() {
        return this.renderType;
    }

    public static CustomEntityTranslucentRenderType get(ResourceLocation resourceLocation) {
        return CACHE.computeIfAbsent(resourceLocation, CustomEntityTranslucentRenderType::new);
    }

    public ResourceLocation texture() {
        return this.texture;
    }

    /** Called by each loader after initial shader loading and every resource reload. */
    public static void setOpaqueShader(ShaderInstance shader) {
        opaqueShader = shader;
    }

    public static void setTransparentShader(ShaderInstance shader) {
        transparentShader = shader;
    }

    public static boolean alphaPassesReady() {
        return opaqueShader != null && transparentShader != null;
    }

    public static RenderType opaquePass(ResourceLocation texture) {
        return OPAQUE_CACHE.computeIfAbsent(texture, key -> alphaPass(key, true));
    }

    public static RenderType transparentPass(ResourceLocation texture) {
        return TRANSPARENT_CACHE.computeIfAbsent(texture, key -> alphaPass(key, false));
    }

    private static RenderType alphaPass(ResourceLocation texture, boolean opaque) {
        // Separate linked shader instances keep the pass uniform stable until deferred draws.
        // Match the original GPU renderer: opaque pixels first, then partial-alpha pixels,
        // with depth writes in both passes and no quad sorting or texture-wide alpha cutoff.
        CompositeState state = CompositeState.builder()
                .setShaderState(new ShaderStateShard(() -> opaque ? opaqueShader : transparentShader))
                .setTextureState(new TextureStateShard(texture, false, false))
                .setTransparencyState(opaque ? NO_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                .setDepthTestState(LEQUAL_DEPTH_TEST)
                .setWriteMaskState(COLOR_DEPTH_WRITE)
                .setCullState(NO_CULL)
                .setLightmapState(LIGHTMAP)
                .setOverlayState(OVERLAY)
                .createCompositeState(true);
        return create(opaque ? "ysm_model_opaque" : "ysm_model_transparent", DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS, 1536, true, false, state);
    }
}
