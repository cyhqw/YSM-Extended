package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.renderer.FirstPersonRenderContext;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;

public final class RenderFirstPlayerBackground {
    private RenderFirstPlayerBackground() {}

    public static void onRenderHand(PoseStack poses, int packedLight, FirstPersonRenderContext.Pass pass) {
        if (pass.backgroundSubmitted() || GeneralConfig.DISABLE_SELF_MODEL.get()
                || GeneralConfig.DISABLE_SELF_HANDS.get()) return;
        PlayerCapability capability = PlayerCapability.get(pass.player()).filter(PlayerCapability::isModelActive).orElse(null);
        if (capability == null) return;
        var assembly = capability.getModelAssembly();
        if (assembly == null || assembly.getAnimationBundle() == null
                || assembly.getAnimationBundle().getArmModel() == null
                || !assembly.getAnimationBundle().getArmModel().hasCustomLimbs) return;
        poses.pushPose();
        try {
            if (pass.bobView()) undoViewBob(poses, pass.walkDistance(), pass.bob());
            poses.translate(0.0, -1.5, 0.0);
            if (RendererManager.getHandRenderer().renderBackground(assembly, capability, poses, packedLight, pass)) {
                pass.markBackgroundSubmitted();
            }
        } finally {
            poses.popPose();
        }
    }

    /** Invert the extracted camera bob in reverse matrix order, not live player fields. */
    public static void undoViewBob(PoseStack poses, float walkDistance, float bob) {
        float phase = walkDistance * Mth.PI;
        poses.mulPose(Axis.XN.rotationDegrees(Math.abs(Mth.cos(phase - 0.2f) * bob) * 5.0f));
        poses.mulPose(Axis.ZN.rotationDegrees(Mth.sin(phase) * bob * 3.0f));
        poses.translate(-Mth.sin(phase) * bob * 0.5f, Math.abs(Mth.cos(phase) * bob), 0.0);
    }
}
