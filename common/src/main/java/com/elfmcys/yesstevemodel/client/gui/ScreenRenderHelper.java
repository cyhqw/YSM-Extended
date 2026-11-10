package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.mixin.client.ScreenAccessor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;

/** Rendering stages for screens which draw their background and content explicitly. */
public final class ScreenRenderHelper {
    private ScreenRenderHelper() {
    }

    /**
     * Draws the registered widgets without running Screen.renderBackground a second time.
     * Since 1.21, Screen.render includes background blur, so calling it after custom content
     * would blur the model previews and text already drawn by the screen.
     */
    public static void renderWidgets(Screen screen, GuiGraphics graphics,
            int mouseX, int mouseY, float partialTick) {
        for (Renderable widget : ((ScreenAccessor) screen).ysm$getRenderables()) {
            widget.render(graphics, mouseX, mouseY, partialTick);
        }
    }
}
