package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;

/** RenderPearl compiles these descriptors on demand for the active subpass and shader resources. */
public final class GpuSkinPipelines {
    private static final RenderPipeline[] PASSES = new RenderPipeline[3];
    private static final EnumMap<OitStage, RenderPipeline> OIT = new EnumMap<>(OitStage.class);
    private static RenderPipeline cutout;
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
            cutout = RenderPipelines.entity(new RenderPipelines.EntityParameters(EntityRenderPipelineVariant.CUTOUT, null));
            PASSES[0] = skin(cutout, format, bones).withShaderDefine("YSM_ALPHA_PASS", 0).build();
            PASSES[1] = skin(CustomEntityTranslucentRenderType.alphaPipeline(true, null), format, bones).build();
            PASSES[2] = skin(CustomEntityTranslucentRenderType.alphaPipeline(false, null), format, bones).build();
            for (OitStage stage : OitStage.values()) {
                OIT.put(stage, skin(CustomEntityTranslucentRenderType.alphaPipeline(false, stage), format, bones).build());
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
        return pipeline == cutout;
    }

    /** Pass 0 draws cutouts, 1 draws opaque samples and 2 draws translucent samples. */
    public static RenderPipeline get(int pass, @Nullable OitStage stage) {
        if (stage == null) return PASSES[pass];
        if (pass != 2) throw new IllegalArgumentException("Only translucent geometry supports OIT");
        return OIT.get(stage);
    }

    private static RenderPipeline.Builder skin(RenderPipeline base, VertexFormat format, BindGroupLayout bones) {
        return CustomEntityTranslucentRenderType.inherit(base)
                .withLocation(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, base.getLocation().getPath() + "_skinned"))
                .withVertexBinding(0, format)
                .withBindGroupLayout(bones)
                .withVertexShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/model_skin"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/model_alpha"))
                .withShaderDefine("YSM_SKINNING");
    }
}
