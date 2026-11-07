package com.elfmcys.yesstevemodel.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import dev.architectury.injectables.annotations.ExpectPlatform;

public final class RenderLivingBridge {
    private RenderLivingBridge() {}

    @ExpectPlatform
    public static boolean firePre(LivingEntityRenderState state, LivingEntityRenderer<?, ?, ?> renderer,
                                  float partialTick, PoseStack poseStack, SubmitNodeCollector nodes) {
        throw new AssertionError();
    }

    @ExpectPlatform
    public static void firePost(LivingEntityRenderState state, LivingEntityRenderer<?, ?, ?> renderer,
                                float partialTick, PoseStack poseStack, SubmitNodeCollector nodes) {
        throw new AssertionError();
    }
}
