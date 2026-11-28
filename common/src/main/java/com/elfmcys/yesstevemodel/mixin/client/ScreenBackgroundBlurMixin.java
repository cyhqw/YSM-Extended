package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.client.wheel.RouletteSessionController;
import com.elfmcys.yesstevemodel.gpu.BlurStack;
import com.elfmcys.yesstevemodel.gpu.GpuCapability;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class ScreenBackgroundBlurMixin {
    @Inject(
            method = "extractRenderStateWithTooltipAndSubtitles",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V")
    )
    private void ysm$blurScreenBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                          float partialTick, CallbackInfo ci) {
        if (!this.getClass().getName().startsWith("com.elfmcys.yesstevemodel.")
                || RouletteSessionController.keepsWorldSharp((Screen)(Object)this)
                || GeneralConfig.BLUR_GUI == null
                || !GeneralConfig.BLUR_GUI.get() || !GpuCapability.isAvailable()) {
            return;
        }

        BlurStack.pushBlur(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0.0f, 24.0f);
        BlurStack.flush(graphics);
    }
}
