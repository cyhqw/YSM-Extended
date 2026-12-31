package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.mixin.client.RenderPipelinesAccessor;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

public final class GpuSkinPipelines {
    private static final RenderPipeline[] PASSES = new RenderPipeline[3];
    private static OitPipelineSet oit;
    private static boolean ready;

    private GpuSkinPipelines() {}

    public static void register() {
        if (ready) return;
        try {
            VertexFormat format = VertexFormat.builder(0)
                    .addAttribute("Position", GpuFormat.RGB32_FLOAT)
                    .addAttribute("UV0", GpuFormat.RG32_FLOAT)
                    .addAttribute("Normal", GpuFormat.RGB32_FLOAT)
                    .addAttribute("Bone", GpuFormat.R32_UINT)
                    .build();
            BindGroupLayout bones = BindGroupLayout.builder().withUniform("YsmBones", UniformType.UNIFORM_BUFFER).build();
            for (int pass = 0; pass < PASSES.length; pass++) {
                RenderPipeline pipeline = skin(pass, false, format, bones)
                        .withLocation(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "pipeline/model_skin_" + pass))
                        .build();
                PASSES[pass] = RenderPipelinesAccessor.ysm$register(pipeline);
            }
            oit = CustomEntityTranslucentRenderType.oitPipelines("ysm_model_skin", skin(2, true, format, bones));
            for (OitStage stage : OitStage.values()) {
                RenderPipelinesAccessor.ysm$register(oit.getPipeline(stage));
            }
            ready = true;
        } catch (RuntimeException | LinkageError failure) {
            YesSteveModel.LOGGER.warn("[YSM] Could not initialize GPU skinning pipelines, using CPU rendering", failure);
        }
    }

    public static boolean ready() {
        return ready;
    }

    static boolean isCutout(RenderPipeline pipeline) {
        return pipeline == RenderPipelines.ENTITY_CUTOUT;
    }

    /** Pass 0 draws cutouts, 1 draws opaque samples and 2 draws translucent samples. */
    public static RenderPipeline get(int pass, @Nullable OitStage stage) {
        if (stage == null) return PASSES[pass];
        if (pass != 2) throw new IllegalArgumentException("Only translucent geometry supports OIT");
        return oit.getPipeline(stage);
    }

    private static RenderPipeline.Builder skin(int pass, boolean oit, VertexFormat format, BindGroupLayout bones) {
        return CustomEntityTranslucentRenderType.modelPipeline(pass, oit)
                .withVertexBinding(0, format)
                .withBindGroupLayout(bones)
                .withVertexShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/model_skin"))
                .withShaderDefine("YSM_SKINNING");
    }
}
