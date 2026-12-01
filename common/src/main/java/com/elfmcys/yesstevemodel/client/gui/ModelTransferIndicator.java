package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.ModelTransferProgress;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

public final class ModelTransferIndicator {
    private static final int MINT = 0xFF86EEE5;
    private static final int MUTED = 0xFFB2C0C7;
    private static final int RAIL = 0xFF35484E;

    private ModelTransferIndicator() {}

    public static MutableComponent status(@Nullable ModelTransferProgress transfer) {
        if (transfer == null) return Component.translatable("gui.yes_steve_model.transfer.remote");
        return switch (transfer.stage()) {
            case QUEUED -> Component.translatable("gui.yes_steve_model.transfer.queued");
            case RECEIVING -> Component.translatable("gui.yes_steve_model.transfer.receiving", transfer.percent());
            case PROCESSING -> Component.translatable("gui.yes_steve_model.transfer.processing");
            case UNAVAILABLE -> Component.translatable("gui.yes_steve_model.transfer.unavailable");
        };
    }

    public static void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height,
                            @Nullable ModelTransferProgress transfer, boolean motion) {
        boolean unavailable = transfer != null && transfer.stage() == ModelTransferProgress.Stage.UNAVAILABLE;
        int center = x + width / 2;
        if (transfer != null && transfer.totalBytes() > 0) {
            int labelY = y + height - font.lineHeight - 3;
            int mosaicTop = y + font.lineHeight + 3;
            TransferMosaic.draw(graphics, x + 3, mosaicTop, width - 6, labelY - 3 - mosaicTop, transfer, motion);
            graphics.centeredText(font, transfer.percent() + "%", center, labelY, MINT);
            if (transfer.stage() == ModelTransferProgress.Stage.PROCESSING)
                graphics.centeredText(font, font.plainSubstrByWidth(status(transfer).getString(), Math.max(1, width - 4)), center, y + 2, MUTED);
            return;
        }
        int ink = MUTED;
        int top = y + (height - 32) / 2;
        graphics.fill(center - 8, top + 9, center - 6, top + 14, ink);
        graphics.fill(center + 6, top + 9, center + 8, top + 14, ink);
        graphics.fill(center - 6, top + 12, center + 6, top + 14, ink);
        if (unavailable) {
            graphics.fill(center - 4, top + 4, center + 4, top + 6, ink);
        } else if (transfer != null && transfer.stage() == ModelTransferProgress.Stage.QUEUED) {
            for (int dot = -5; dot <= 3; dot += 4)
                graphics.fill(center + dot, top + 6, center + dot + 2, top + 8, ink);
        } else {
            graphics.fill(center - 1, top, center + 1, top + 8, ink);
            graphics.fill(center - 5, top + 4, center - 3, top + 6, ink);
            graphics.fill(center + 3, top + 4, center + 5, top + 6, ink);
            graphics.fill(center - 3, top + 6, center + 3, top + 8, ink);
            graphics.fill(center - 1, top + 8, center + 1, top + 10, ink);
        }
        String label = compactLabel(transfer);
        graphics.centeredText(font, font.plainSubstrByWidth(label, Math.max(1, width - 4)), center, top + 18, ink);
    }

    static String compactLabel(@Nullable ModelTransferProgress transfer) {
        return transfer != null && transfer.stage() == ModelTransferProgress.Stage.RECEIVING
                ? transfer.percent() + "%" : status(transfer).getString();
    }

    static void drawRail(GuiGraphicsExtractor graphics, int left, int railY, int railWidth,
                         ModelTransferProgress transfer, boolean motion) {
        if (railWidth <= 0) return;
        graphics.fill(left, railY, left + railWidth, railY + 3, RAIL);
        int filled = Math.round(railWidth * transfer.fraction());
        if (filled > 0) {
            graphics.fill(left, railY, left + filled, railY + 3, 0xFF42BFB9);
            graphics.fill(left + filled - 1, railY, left + filled, railY + 3, MINT);
            if (motion && transfer.stage() == ModelTransferProgress.Stage.RECEIVING && filled > 3) {
                int packet = (int) (Util.getMillis() % 1200 * filled / 1200);
                graphics.fill(left + packet, railY, left + Math.min(packet + 3, filled), railY + 3, MINT);
            }
        }
        for (int notch = 5; notch < railWidth; notch += 6)
            graphics.fill(left + notch, railY + 1, left + notch + 1, railY + 3, 0xFF172B30);
    }
}
