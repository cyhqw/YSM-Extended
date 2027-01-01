package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.geckolib3.geo.GpuSkinRenderer;
import com.elfmcys.yesstevemodel.client.renderer.HandItemRenderer;
import com.elfmcys.yesstevemodel.client.wheel.WheelCamera;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.CameraType;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class FirstPersonGameRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void ysm$beginDisplayedFrame(CallbackInfo ci) {
        HandItemRenderer.beginFrame();
        GpuSkinRenderer.beginFrame();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ysm$closeSkinRenderer(CallbackInfo ci) {
        GpuSkinRenderer.close();
    }

    @ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Options;getCameraType()Lnet/minecraft/client/CameraType;"))
    private CameraType ysm$wheelPerspective(CameraType cameraType) {
        return WheelCamera.effective(cameraType);
    }
}
