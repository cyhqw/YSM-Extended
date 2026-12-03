package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.mixin.client.RenderPipelinesAccessor;
import com.elfmcys.yesstevemodel.mixin.client.RenderTypeInvoker;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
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
        pipelinesRegistered = true;
    }

    public static boolean alphaPassesReady() {
        return pipelinesRegistered;
    }

    public static RenderType get(Identifier texture) {
        // Iris owns shaderpack alpha/PBR programs; Real Camera must see each textured quad once.
        if (RealCameraCapture.isCapturing() || IrisCompat.isShaderPackInUse()) {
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
        return RenderTypeInvoker.ysm$create(name, RenderSetup.builder(pipeline)
                .withTexture("Sampler0", texture)
                .useLightmap()
                .useOverlay()
                .affectsCrumbling()
                .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
                .createRenderSetup());
    }

    private static RenderPipeline alphaPipeline(boolean opaque) {
        return RenderPipeline.builder(RenderPipelinesAccessor.ysm$getEntitySnippet())
                .withLocation(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID,
                        opaque ? "pipeline/model_opaque" : "pipeline/model_transparent"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/model_alpha"))
                .withShaderDefine("YSM_ALPHA_PASS", opaque ? 1 : 2)
                .withShaderDefine("PER_FACE_LIGHTING")
                .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                .withColorTargetState(opaque ? ColorTargetState.DEFAULT : new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
                .withCull(false)
                .build();
    }

    private static final class AlphaPipelines {
        private static final RenderPipeline OPAQUE = alphaPipeline(true);
        private static final RenderPipeline TRANSPARENT = alphaPipeline(false);
    }
}
