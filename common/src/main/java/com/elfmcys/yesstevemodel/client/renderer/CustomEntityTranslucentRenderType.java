package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.geckolib3.geo.GpuSkinPipelines;
import com.elfmcys.yesstevemodel.mixin.client.RenderPipelinesAccessor;
import com.elfmcys.yesstevemodel.mixin.client.RenderTypeInvoker;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.client.renderer.oit.OitStage;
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

public final class CustomEntityTranslucentRenderType {

    private static final Map<Identifier, RenderType> CACHE = new HashMap<>();
    private static final Map<Identifier, RenderType> OPAQUE_CACHE = new HashMap<>();
    private static final Map<Identifier, RenderType> TRANSPARENT_CACHE = new HashMap<>();
    private static final Map<RenderType, Identifier> TEXTURES = new IdentityHashMap<>();
    private static boolean pipelinesRegistered;

    private CustomEntityTranslucentRenderType() {}

    /** Register before the initial shader reload; Minecraft recompiles these on resource reload. */
    public static void registerPipelines() {
        if (pipelinesRegistered) return;
        RenderPipelinesAccessor.ysm$register(AlphaPipelines.OPAQUE);
        RenderPipelinesAccessor.ysm$register(AlphaPipelines.TRANSPARENT);
        for (OitStage stage : OitStage.values()) {
            RenderPipelinesAccessor.ysm$register(AlphaPipelines.OIT.getPipeline(stage));
        }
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
            RenderType type = create("entity_translucent_ysm", location, RenderPipelines.ENTITY_TRANSLUCENT);
            TEXTURES.put(type, location);
            return type;
        });
    }

    /** Only the base type is routable; pass types must not recursively enter alpha routing. */
    public static @Nullable Identifier textureOf(RenderType type) {
        return TEXTURES.get(type);
    }

    /** Release the cached render types when the texture manager retires the texture. */
    public static void release(Identifier texture) {
        RenderType base = CACHE.remove(texture);
        if (base != null) TEXTURES.remove(base);
        OPAQUE_CACHE.remove(texture);
        TRANSPARENT_CACHE.remove(texture);
    }

    public static RenderType opaquePass(Identifier texture) {
        return OPAQUE_CACHE.computeIfAbsent(texture,
                location -> create("ysm_model_opaque", location, AlphaPipelines.OPAQUE));
    }

    public static RenderType transparentPass(Identifier texture) {
        return TRANSPARENT_CACHE.computeIfAbsent(texture,
                location -> create("ysm_model_transparent", location, AlphaPipelines.TRANSPARENT));
    }

    private static RenderType create(String name, Identifier texture, RenderPipeline pipeline) {
        // Preserve primitive order. Both alpha passes also retain depth writes.
        var setup = RenderSetup.builder(pipeline)
                .withTexture("Sampler0", texture)
                .useLightmap()
                .useOverlay()
                .affectsCrumbling()
                .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE);
        if (pipeline == AlphaPipelines.TRANSPARENT) setup.setOitPipelines(AlphaPipelines.OIT);
        if (pipeline == RenderPipelines.ENTITY_TRANSLUCENT) setup.setOitPipelines(RenderPipelines.OIT_ENTITY);
        return RenderTypeInvoker.ysm$create(name, setup.createRenderSetup());
    }

    /** Pass 0 draws cutouts, 1 draws opaque samples and 2 draws translucent samples. */
    public static RenderPipeline.Builder modelPipeline(int pass, boolean oit) {
        var snippet = oit ? RenderPipelinesAccessor.ysm$getOitEntitySnippet() : RenderPipelinesAccessor.ysm$getEntitySnippet();
        var builder = RenderPipeline.builder(snippet)
                .withFragmentShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/model_alpha"))
                .withShaderDefine("YSM_ALPHA_PASS", pass)
                .withShaderDefine("PER_FACE_LIGHTING")
                .withCull(false);
        if (oit) return builder;
        return builder.withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                .withColorTargetState(pass == 2 ? new ColorTargetState(BlendFunction.TRANSLUCENT) : ColorTargetState.DEFAULT)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true));
    }

    public static OitPipelineSet oitPipelines(String name, RenderPipeline.Builder builder) {
        // Only the accumulation stage samples the overlay and light map.
        return OitPipelineSet.builder(name, builder)
                .withAccumulateModifier(pipeline -> pipeline.withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                        .withBindGroupLayout(BindGroupLayouts.SAMPLER2))
                .build();
    }

    private static final class AlphaPipelines {
        private static final RenderPipeline OPAQUE = modelPipeline(1, false)
                .withLocation(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "pipeline/model_opaque")).build();
        private static final RenderPipeline TRANSPARENT = modelPipeline(2, false)
                .withLocation(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "pipeline/model_transparent")).build();
        private static final OitPipelineSet OIT = oitPipelines("ysm_model", modelPipeline(2, true));
    }
}
