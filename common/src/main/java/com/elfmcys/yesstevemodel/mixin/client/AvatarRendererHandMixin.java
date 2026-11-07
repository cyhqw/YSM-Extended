package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.event.ReplacePlayerHandRenderEvent;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererHandMixin {
    @Inject(method = "renderRightHand", at = @At("HEAD"), cancellable = true)
    private void ysm$renderRightHand(PoseStack poses, SubmitNodeCollector nodes, int packedLight,
            Identifier skin, boolean hasSleeve, CallbackInfo ci) {
        if (ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.RIGHT, poses, nodes, packedLight)) ci.cancel();
    }

    @Inject(method = "renderLeftHand", at = @At("HEAD"), cancellable = true)
    private void ysm$renderLeftHand(PoseStack poses, SubmitNodeCollector nodes, int packedLight,
            Identifier skin, boolean hasSleeve, CallbackInfo ci) {
        if (ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.LEFT, poses, nodes, packedLight)) ci.cancel();
    }
}
