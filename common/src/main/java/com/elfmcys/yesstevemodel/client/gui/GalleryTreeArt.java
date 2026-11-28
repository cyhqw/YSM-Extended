package com.elfmcys.yesstevemodel.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

final class GalleryTreeArt {
    private GalleryTreeArt() {}

    static void disclosure(GuiGraphicsExtractor graphics, int center, int middle, boolean open, int color) {
        for (int step = 0; step < 3; step++) {
            if (open) graphics.fill(center - 2 + step, middle - 1 + step, center + 3 - step, middle + step, color);
            else graphics.fill(center - 1 + step, middle - 2 + step, center + step, middle + 3 - step, color);
        }
    }

    static void library(GuiGraphicsExtractor graphics, int left, int top, int color) {
        for (int offset = 0; offset <= 5; offset += 5) {
            graphics.fill(left + offset, top, left + offset + 3, top + 3, color);
            graphics.fill(left + offset, top + 5, left + offset + 3, top + 8, color);
        }
    }

    static void source(GuiGraphicsExtractor graphics, int left, int top, String source, int color) {
        switch (source) {
            case "builtin" -> {
                graphics.fill(left, top, left + 9, top + 2, color);
                graphics.fill(left + 1, top + 3, left + 3, top + 8, color);
                graphics.fill(left + 6, top + 3, left + 8, top + 8, color);
                graphics.fill(left + 3, top + 4, left + 6, top + 8, color);
            }
            case "custom" -> {
                graphics.outline(left, top, 9, 6, color);
                graphics.fill(left + 4, top + 6, left + 5, top + 7, color);
                graphics.fill(left + 2, top + 7, left + 7, top + 8, color);
            }
            case "server" -> {
                for (int offset = 0; offset <= 4; offset += 4) {
                    graphics.outline(left, top + offset, 9, 3, color);
                    graphics.fill(left + 2, top + offset + 1, left + 3, top + offset + 2, color);
                }
            }
            default -> {
                graphics.outline(left, top, 9, 8, color);
                graphics.fill(left + 2, top + 3, left + 7, top + 4, color);
            }
        }
    }

    static void folder(GuiGraphicsExtractor graphics, int left, int top, boolean open, int face, int shade) {
        graphics.fill(left, top + 1, left + 4, top + 3, shade);
        graphics.fill(left, top + 2, left + 9, top + 8, shade);
        if (open) {
            graphics.fill(left + 2, top + 4, left + 10, top + 6, face);
            graphics.fill(left + 1, top + 6, left + 9, top + 8, face);
        } else graphics.fill(left, top + 3, left + 9, top + 7, face);
    }
}
