package com.elfmcys.yesstevemodel.api.client.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

public final class RenderLivingBridgeImpl {
    private RenderLivingBridgeImpl() {}

    public static boolean firePre(LivingEntityRenderState state, LivingEntityRenderer<?, ?, ?> renderer,
                                  float partialTick, PoseStack poseStack, SubmitNodeCollector nodes) {
        return false;
    }

    public static void firePost(LivingEntityRenderState state, LivingEntityRenderer<?, ?, ?> renderer,
                                float partialTick, PoseStack poseStack, SubmitNodeCollector nodes) {
        
    }
}
