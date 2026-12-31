package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.renderer.FirstPersonRenderContext;
import com.elfmcys.yesstevemodel.geckolib3.geo.GpuSkinRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class FirstPersonGameRendererMixin {
    @Inject(method = "extractOptions", at = @At("RETURN"))
    private void ysm$extractWheelPerspective(CallbackInfo callback) {
        var state = ((GameRenderer)(Object)this).gameRenderState().optionsRenderState;
        state.cameraType = com.elfmcys.yesstevemodel.client.wheel.WheelCamera.effective(state.cameraType);
    }
    @Inject(method = "render", at = @At("HEAD"))
    private void ysm$beginDisplayedFrame(CallbackInfo ci) {
        FirstPersonRenderContext.beginFrame();
        GpuSkinRenderer.beginFrame();
    }
}
