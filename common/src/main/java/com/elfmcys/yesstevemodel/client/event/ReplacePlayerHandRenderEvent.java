package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.client.renderer.FirstPersonRenderContext;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.HumanoidArm;

public class ReplacePlayerHandRenderEvent {

    private ReplacePlayerHandRenderEvent() {
    }

    public static boolean onRenderArm(HumanoidArm arm, PoseStack poseStack, SubmitNodeCollector nodes, int packedLight) {
        if (GeneralConfig.DISABLE_SELF_MODEL.get() || GeneralConfig.DISABLE_SELF_HANDS.get()) {
            return false;
        }
        FirstPersonRenderContext.Pass pass = FirstPersonRenderContext.current();
        if (pass == null || pass.nodes() != nodes) return false;
        boolean[] cancelled = {false};
        PlayerCapability.get(pass.player()).ifPresent(cap -> {
            if (!cap.isModelActive()) {
                return;
            }
            ModelAssembly context = cap.getModelAssembly();
            if (context == null || context.getAnimationBundle() == null || !hasArmBone(arm, context.getAnimationBundle().getArmModel())) {
                return;
            }
            cancelled[0] = RendererManager.getHandRenderer().renderHandItem(context, cap, arm, poseStack, packedLight, pass);
        });
        return cancelled[0];
    }

    private static boolean hasArmBone(HumanoidArm humanoidArm, GeoModel meshData) {
        if (meshData == null) return false;
        if (humanoidArm == HumanoidArm.LEFT) {
            return meshData.hasCustomLeftHand;
        }
        return meshData.hasCustomRightHand;
    }
}
