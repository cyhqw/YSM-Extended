package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.wheel.RouletteSessionController;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class WheelMouseMixin {
    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void ysm$wheel(long window, int button, int action, int modifiers, CallbackInfo callback) {
        if (RouletteSessionController.mouse(window, action, button)) callback.cancel();
    }
}
