package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.util.Color;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.EModelRenderCycle;
import com.elfmcys.yesstevemodel.geckolib3.util.IRenderCycle;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface IGeoRenderer<T extends AnimatableEntity<?>> {
    default PreparedModelMesh extractMesh(AnimatedGeoModel model, T animatable, PoseStack localPose,
            int renderPartMask, int packedLight, int packedOverlay,
            float red, float green, float blue, float alpha) {
        return extractMesh(model, animatable, localPose, renderPartMask, packedLight, packedOverlay,
                red, green, blue, alpha, -1);
    }

    default PreparedModelMesh extractMesh(AnimatedGeoModel model, T animatable, PoseStack localPose,
            int renderPartMask, int packedLight, int packedOverlay,
            float red, float green, float blue, float alpha, int textureIndex) {
        animatable.resetAnimationState();
        PreparedModelMesh mesh = JavaModelRenderer.prepareMesh(localPose.last(), model.getGeoModel(),
                model.getMatrixData(), model.getAbsPivotData(), renderPartMask, packedLight,
                packedOverlay, red, green, blue, alpha, textureIndex);
        setCurrentModelRenderCycle(EModelRenderCycle.REPEATED);
        return mesh;
    }

    default void renderEarly(T animatable, PoseStack poseStack, float partialTick) {
        if (getCurrentModelRenderCycle() == EModelRenderCycle.INITIAL) {
            float width = animatable.getHeightScale();
            float height = animatable.getWidthScale();
            poseStack.scale(width, height, width);
        }
    }

    @Nullable
    default RenderType getRenderType(Identifier resourceLocation, boolean z, boolean z2, boolean z3) {
        if (z) {
            if (z3) {
                return CustomEntityTranslucentRenderType.get(resourceLocation);
            }
            return RenderTypes.entityCutout(resourceLocation);
        }
        if (z2) {
            return RenderTypes.outline(resourceLocation);
        }
        return null;
    }

    default Color getRenderColor(T animatable, float partialTick) {
        return Color.WHITE;
    }

    @NotNull
    default IRenderCycle getCurrentModelRenderCycle() {
        return EModelRenderCycle.INITIAL;
    }

    default void setCurrentModelRenderCycle(IRenderCycle cycle) {
    }
}
