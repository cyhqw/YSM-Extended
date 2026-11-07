package com.elfmcys.yesstevemodel.api.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

@FunctionalInterface
public interface HudOverlay {
    void render(GuiGraphicsExtractor graphics, Font font, float partialTick, int screenWidth, int screenHeight);
}
