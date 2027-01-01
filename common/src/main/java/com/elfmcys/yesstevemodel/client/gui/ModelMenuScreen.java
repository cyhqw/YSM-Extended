package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.GpuCapability;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public abstract class ModelMenuScreen extends Screen {
    protected ModelMenuScreen(Component title) {
        super(title);
    }

    @Override
    protected final void renderBlurredBackground(float partialTick) {
        if (GeneralConfig.BLUR_GUI != null && GeneralConfig.BLUR_GUI.get() && GpuCapability.isAvailable()) {
            super.renderBlurredBackground(partialTick);
        }
    }
}
