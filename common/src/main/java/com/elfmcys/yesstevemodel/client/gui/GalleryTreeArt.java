package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class GalleryTreeArt {
    private GalleryTreeArt() {}

    static void disclosure(GuiGraphicsExtractor graphics, int center, int middle, boolean open, int color) {
        (open ? UiIcon.CHEVRON_DOWN : UiIcon.CHEVRON_RIGHT).draw(graphics, center - 4, middle - 4, 8, color);
    }

    static void library(GuiGraphicsExtractor graphics, int left, int top, int color) {
        UiIcon.GRID.draw(graphics, left, top - 1, 10, color);
    }

    static void source(GuiGraphicsExtractor graphics, int left, int top, String source, int color) {
        UiIcon icon = switch (source) {
            case "builtin" -> UiIcon.ARCHIVE;
            case "custom" -> UiIcon.MONITOR;
            case "server" -> UiIcon.SERVER;
            default -> UiIcon.FOLDER;
        };
        icon.draw(graphics, left, top - 1, 10, color);
    }

    static void folder(GuiGraphicsExtractor graphics, int left, int top, boolean open, int face, int shade) {
        (open ? UiIcon.FOLDER_OPEN : UiIcon.FOLDER).draw(graphics, left, top - 1, 10, open ? face : shade);
    }
}
