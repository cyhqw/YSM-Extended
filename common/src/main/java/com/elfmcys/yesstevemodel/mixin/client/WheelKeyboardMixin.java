package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.wheel.RouletteSessionController;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class WheelKeyboardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void ysm$wheel(long window, int keyCode, int scanCode, int action, int modifiers, CallbackInfo callback) {
        if (RouletteSessionController.key(window, action, keyCode, scanCode)) callback.cancel();
    }
}
