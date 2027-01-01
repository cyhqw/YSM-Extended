package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.client.wheel.WheelCamera;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;

public final class RenderFirstPlayerBackground {
    private RenderFirstPlayerBackground() {}

    public static void onRenderHand(LocalPlayer player, PoseStack poses, MultiBufferSource buffers,
                                    int packedLight, float partialTick) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != player || WheelCamera.showingBody() || GeneralConfig.DISABLE_SELF_MODEL.get()
                || GeneralConfig.DISABLE_SELF_HANDS.get()) return;
        PlayerCapability capability = PlayerCapability.get(player).filter(PlayerCapability::isModelActive).orElse(null);
        if (capability == null) return;
        var assembly = capability.getModelAssembly();
        if (assembly == null || assembly.getAnimationBundle() == null
                || assembly.getAnimationBundle().getArmModel() == null
                || !assembly.getAnimationBundle().getArmModel().hasCustomLimbs) return;
        poses.pushPose();
        try {
            if (client.options.bobView().get() && client.getCameraEntity() == player) {
                undoViewBob(poses, player, partialTick);
            }
            poses.translate(0.0, -1.5, 0.0);
            RendererManager.getHandRenderer().renderBackground(player, assembly, capability, poses, buffers,
                    packedLight, partialTick);
        } finally {
            poses.popPose();
        }
    }

    /** Invert GameRenderer.bobView in reverse matrix order. */
    private static void undoViewBob(PoseStack poses, LocalPlayer player, float partialTick) {
        float distance = -(player.walkDist + (player.walkDist - player.walkDistO) * partialTick);
        float phase = distance * Mth.PI;
        float bob = Mth.lerp(partialTick, player.oBob, player.bob);
        poses.mulPose(Axis.XN.rotationDegrees(Math.abs(Mth.cos(phase - 0.2f) * bob) * 5.0f));
        poses.mulPose(Axis.ZN.rotationDegrees(Mth.sin(phase) * bob * 3.0f));
        poses.translate(-Mth.sin(phase) * bob * 0.5f, Math.abs(Mth.cos(phase) * bob), 0.0);
    }
}
