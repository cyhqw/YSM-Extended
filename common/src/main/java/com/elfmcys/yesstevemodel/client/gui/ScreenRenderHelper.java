package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.mixin.client.ScreenAccessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;

/** Helpers for extracting custom screen content into deferred GUI render states. */
public final class ScreenRenderHelper {
    private ScreenRenderHelper() {
    }

    /** Extracts only widgets; Screen's final wrapper owns the background stage. */
    public static void renderWidgets(Screen screen, GuiGraphicsExtractor graphics,
            int mouseX, int mouseY, float partialTick) {
        for (Renderable widget : ((ScreenAccessor) screen).ysm$getRenderables()) {
            widget.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }
    }

    public static void extractScrolledWidget(AbstractWidget widget, GuiGraphicsExtractor graphics,
            int mouseX, int mouseY, float partialTick, int offsetX, int offsetY) {
        int x = widget.getX();
        int y = widget.getY();
        // Hover/scissor tests in AbstractWidget use screen coordinates, not the pose transform.
        widget.setX(x - offsetX);
        widget.setY(y - offsetY);
        try {
            widget.extractRenderState(graphics, mouseX, mouseY, partialTick);
        } finally {
            widget.setX(x);
            widget.setY(y);
        }
    }
}
