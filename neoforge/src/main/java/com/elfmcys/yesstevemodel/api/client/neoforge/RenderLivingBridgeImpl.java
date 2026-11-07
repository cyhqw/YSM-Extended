package com.elfmcys.yesstevemodel.api.client.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class RenderLivingBridgeImpl {
    private RenderLivingBridgeImpl() {}

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static boolean firePre(LivingEntityRenderState state, LivingEntityRenderer<?, ?, ?> renderer,
                                  float partialTick, PoseStack poseStack, SubmitNodeCollector nodes) {
        return NeoForge.EVENT_BUS.post(new RenderLivingEvent.Pre<>(state, (LivingEntityRenderer) renderer, partialTick, poseStack, nodes)).isCanceled();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void firePost(LivingEntityRenderState state, LivingEntityRenderer<?, ?, ?> renderer,
                                float partialTick, PoseStack poseStack, SubmitNodeCollector nodes) {
        NeoForge.EVENT_BUS.post(new RenderLivingEvent.Post<>(state, (LivingEntityRenderer) renderer, partialTick, poseStack, nodes));
    }
}
