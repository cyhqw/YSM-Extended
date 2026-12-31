package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.geckolib3.geo.GpuSkinPipelines;
import com.elfmcys.yesstevemodel.mixin.client.RenderTypeInvoker;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCapture;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

public final class CustomEntityTranslucentRenderType {

    private static final Map<Identifier, RenderType> CACHE = new HashMap<>();
    private static final Map<Identifier, RenderType> OPAQUE_CACHE = new HashMap<>();
    private static final Map<Identifier, RenderType> TRANSPARENT_CACHE = new HashMap<>();
    private static final Map<RenderType, Identifier> TEXTURES = new IdentityHashMap<>();
    private static final Map<AlphaPipelineKey, RenderPipeline> ALPHA_PIPELINES = new HashMap<>();
    private static boolean pipelinesRegistered;

    private CustomEntityTranslucentRenderType() {}

    /** Prepare the dynamic pipeline variants before model rendering starts. */
    public static void registerPipelines() {
        if (pipelinesRegistered) return;
        alphaPipeline(true, null);
        alphaPipeline(false, null);
        for (OitStage stage : OitStage.values()) alphaPipeline(false, stage);
        pipelinesRegistered = true;
        GpuSkinPipelines.register();
    }

    public static boolean alphaPassesReady() {
        return pipelinesRegistered;
    }

    public static RenderType get(Identifier texture) {
        // Iris owns shaderpack alpha/PBR programs; Real Camera must see each textured quad once.
        if (RealCameraCapture.isCapturing() || !IrisCompat.allowsCustomPipelines()) {
            return RenderTypes.entityTranslucent(texture);
        }
        return CACHE.computeIfAbsent(texture, location -> {
            RenderType type = create("entity_translucent_ysm", location,
                    stage -> RenderPipelines.entity(new RenderPipelines.EntityParameters(
                            EntityRenderPipelineVariant.TRANSLUCENT, stage)));
            TEXTURES.put(type, location);
            return type;
        });
    }

    /** Only the base type is routable; pass types must not recursively enter alpha routing. */
    public static @Nullable Identifier textureOf(RenderType type) {
        return TEXTURES.get(type);
    }

    /** Called by the texture provider when its handle is actually retired, including reloads. */
    public static void release(Identifier texture) {
        RenderType base = CACHE.remove(texture);
        if (base != null) TEXTURES.remove(base);
        OPAQUE_CACHE.remove(texture);
        TRANSPARENT_CACHE.remove(texture);
    }

    public static RenderType opaquePass(Identifier texture) {
        return OPAQUE_CACHE.computeIfAbsent(texture,
                location -> create("ysm_model_opaque", location,
                        stage -> stage == null ? alphaPipeline(true, null) : null));
    }

    public static RenderType transparentPass(Identifier texture) {
        return TRANSPARENT_CACHE.computeIfAbsent(texture,
                location -> create("ysm_model_transparent", location, stage -> alphaPipeline(false, stage)));
    }

    private static RenderType create(String name, Identifier texture, Function<OitStage, RenderPipeline> pipeline) {
        return RenderTypeInvoker.ysm$create(name, RenderSetup.builder(pipeline)
                .withTexture("Sampler0", texture)
                .useLightmap()
                .useOverlay()
                .affectsCrumbling()
                .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
                .createRenderSetup());
    }

    /** Preserve the entity shader inputs and each OIT stage's attachment layout. */
    public static RenderPipeline.Builder inherit(RenderPipeline base) {
        return RenderPipeline.builder(new RenderPipeline.Snippet(base.getShaders(),
                Optional.of(base.getShaderDefines()), Optional.of(base.getBindGroupLayouts()),
                base.getColorTargetStates().toArray(ColorTargetState[]::new), base.getColorTargetStates().size(),
                Optional.ofNullable(base.getDepthStencilState()), Optional.of(base.getPolygonMode()),
                Optional.of(base.isCull()), base.getVertexFormatBindings().toArray(VertexFormat[]::new),
                Optional.of(base.getPrimitiveTopology()), base.pushConstantSize()));
    }

    public static RenderPipeline alphaPipeline(boolean opaque, @Nullable OitStage stage) {
        return ALPHA_PIPELINES.computeIfAbsent(new AlphaPipelineKey(opaque, stage), key -> {
            RenderPipeline base = RenderPipelines.entity(new RenderPipelines.EntityParameters(
                    EntityRenderPipelineVariant.TRANSLUCENT, key.stage()));
            String name = key.opaque() ? "model_opaque" : "model_transparent";
            if (key.stage() != null) name += "_" + key.stage().name().toLowerCase(java.util.Locale.ROOT);
            RenderPipeline.Builder builder = inherit(base)
                    .withLocation(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "pipeline/" + name))
                    .withFragmentShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/model_alpha"))
                    .withShaderDefine("YSM_ALPHA_PASS", key.opaque() ? 1 : 2);
            if (key.opaque()) builder.withColorTargetState(ColorTargetState.DEFAULT);
            if (key.stage() == null) {
                builder.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true));
            }
            return builder.build();
        });
    }

    private record AlphaPipelineKey(boolean opaque, @Nullable OitStage stage) {}
}
