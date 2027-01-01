package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.mixin.client.ScreenAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;

/** Draws widgets in the order and clipping regions chosen by each model screen. */
public final class ScreenRenderHelper {
    private ScreenRenderHelper() {
    }

    public static void blit(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height) {
        blit(graphics, texture, x, y, width, height, 0, 0, width, height, width, height, 0xFFFFFFFF);
    }

    public static void blit(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height,
                            float u, float v, int regionWidth, int regionHeight, int textureWidth, int textureHeight, int tint) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f,
                (tint & 255) / 255f, (tint >>> 24) / 255f);
        try {
            graphics.blit(texture, x, y, width, height, u, v, regionWidth, regionHeight, textureWidth, textureHeight);
        } finally {
            graphics.setColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
        }
    }

    /** Screen.render also draws the background, which would blur existing previews. */
    public static void renderWidgets(Screen screen, GuiGraphics graphics,
            int mouseX, int mouseY, float partialTick) {
        for (Renderable widget : ((ScreenAccessor) screen).ysm$getRenderables()) {
            widget.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    public static void renderScrolledWidget(AbstractWidget widget, GuiGraphics graphics,
            int mouseX, int mouseY, float partialTick, int offsetX, int offsetY) {
        int x = widget.getX();
        int y = widget.getY();
        // Hover/scissor tests in AbstractWidget use screen coordinates, not the pose transform.
        widget.setX(x - offsetX);
        widget.setY(y - offsetY);
        try {
            widget.render(graphics, mouseX, mouseY, partialTick);
        } finally {
            widget.setX(x);
            widget.setY(y);
        }
    }
}
