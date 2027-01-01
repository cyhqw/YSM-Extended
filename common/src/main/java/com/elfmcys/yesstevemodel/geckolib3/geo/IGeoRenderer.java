package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.util.Color;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.EModelRenderCycle;
import com.elfmcys.yesstevemodel.geckolib3.util.IRenderCycle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCompat;

public interface IGeoRenderer<T extends AnimatableEntity<?>> {
    MultiBufferSource getCurrentRTB();

    default void setCurrentRTB(MultiBufferSource bufferSource) {
    }

    default void renderWithBone(AnimatedGeoModel model, T animatable, float partialTick, PoseStack poseStack, @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer vertexConsumer, int packedLight, int packedOverlayIn, float red, float green, float blue, float alpha) {
        setCurrentRTB(bufferSource);
        renderEarly(animatable, poseStack, partialTick, bufferSource, vertexConsumer, packedLight, packedOverlayIn, red, green, blue, alpha);
        renderLate(animatable, poseStack, partialTick, bufferSource, vertexConsumer, packedLight, packedOverlayIn, red, green, blue, alpha);
    }

    default void renderWithBoneAndRenderType(AnimatedGeoModel model, T animatable, float partialTick, RenderType renderType, PoseStack poseStack, @Nullable MultiBufferSource bufferSource, int i, @Nullable VertexConsumer vertexConsumer, int i2, int i3, float f2, float f3, float f4, float f5) {
        animatable.resetAnimationState();
        if (RealCameraCompat.isVertexCapture(bufferSource)) {
            RenderType captureType = renderType instanceof CustomEntityTranslucentRenderType translucent
                    ? RenderType.entityTranslucent(translucent.texture()) : renderType;
            JavaModelRenderer.renderCapturedMesh(vertexConsumer == null ? bufferSource.getBuffer(captureType) : vertexConsumer, poseStack.last(),
                    model.getGeoModel(), model.getMatrixData(), model.getAbsPivotData(), i, 0,
                    i2, i3, f2, f3, f4, f5);
        } else if (vertexConsumer == null && renderType instanceof CustomEntityTranslucentRenderType translucent) {
            JavaModelRenderer.renderMeshWithAlphaPasses(bufferSource, poseStack.last(), model.getGeoModel(),
                    model.getMatrixData(), model.getAbsPivotData(), i, 0, i2, i3, f2, f3, f4, f5, translucent.texture());
        } else if (vertexConsumer == null && bufferSource instanceof MultiBufferSource.BufferSource immediate
                && GpuSkinRenderer.enabled() && animatable.getTextureLocation() != null
                && renderType == RenderType.entityCutoutNoCull(animatable.getTextureLocation())) {
            JavaModelRenderer.renderCutout(immediate, renderType, poseStack.last(), model.getGeoModel(),
                    model.getMatrixData(), model.getAbsPivotData(), i2, i3, f2, f3, f4, f5);
        } else {
            if (vertexConsumer == null) vertexConsumer = bufferSource.getBuffer(renderType);
            JavaModelRenderer.renderMesh(vertexConsumer, poseStack.last(), model.getGeoModel(), model.getMatrixData(),
                    model.getAbsPivotData(), i, 0, i2, i3, f2, f3, f4, f5, animatable.getTextureLocation());
        }
        setCurrentModelRenderCycle(EModelRenderCycle.REPEATED);
    }

    default void renderEarly(T animatable, PoseStack poseStack, float partialTick,
                             @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer, int packedLight,
                             int packedOverlayIn, float red, float green, float blue, float alpha) {
        if (getCurrentModelRenderCycle() == EModelRenderCycle.INITIAL) {
            float width = animatable.getHeightScale();
            float height = animatable.getWidthScale();
            poseStack.scale(width, height, width);
        }
    }

    default void renderLate(T animatable, PoseStack poseStack, float partialTick, MultiBufferSource bufferSource,
                            @Nullable VertexConsumer buffer, int packedLight, int packedOverlayIn, float red, float green, float blue,
                            float alpha) {
    }

    @Nullable
    default RenderType getRenderType(ResourceLocation resourceLocation, boolean z, boolean z2, boolean z3) {
        if (z) {
            if (z3) {
                return CustomEntityTranslucentRenderType.get(resourceLocation);
            }
            return RenderType.entityCutoutNoCull(resourceLocation);
        }
        if (z2) {
            return RenderType.outline(resourceLocation);
        }
        return null;
    }

    default Color getRenderColor(T animatable, float partialTick, PoseStack poseStack, @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer, int packedLight) {
        return Color.WHITE;
    }

    @NotNull
    default IRenderCycle getCurrentModelRenderCycle() {
        return EModelRenderCycle.INITIAL;
    }

    default void setCurrentModelRenderCycle(IRenderCycle cycle) {
    }
}
