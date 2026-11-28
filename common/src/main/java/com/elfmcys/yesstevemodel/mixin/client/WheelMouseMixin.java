package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.wheel.RouletteSessionController;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class WheelMouseMixin {
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void ysm$wheel(long window, MouseButtonInfo button, int action, CallbackInfo callback) {
        if (RouletteSessionController.mouse(window, action, new MouseButtonEvent(0, 0, button))) callback.cancel();
    }
}
