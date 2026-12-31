package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.Identifier;

public final class GpuSkinPipelines {
    private static final RenderPipeline[] PASSES = new RenderPipeline[3];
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
            String[] names = {"cutout", "opaque", "transparent"};
            for (int pass = 0; pass < PASSES.length; pass++) {
                PASSES[pass] = CustomEntityTranslucentRenderType.modelPipeline(names[pass] + "_skinned", pass)
                        .withVertexBinding(0, format)
                        .withBindGroupLayout(bones)
                        .withVertexShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/model_skin"))
                        .withShaderDefine("YSM_SKINNING")
                        .build();
            }
            ready = true;
        } catch (RuntimeException | LinkageError failure) {
            YesSteveModel.LOGGER.warn("[YSM] Could not initialize GPU skinning pipelines, using CPU rendering", failure);
        }
    }

    public static boolean ready() {
        return ready;
    }

    static RenderPipeline get(int pass) {
        return PASSES[pass];
    }
}
