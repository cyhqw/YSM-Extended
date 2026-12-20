package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.ModelTransferProgress;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

public final class ModelTransferIndicator {
    private static final int MINT = 0xFF86EEE5;
    private static final int MUTED = 0xFFB2C0C7;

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
        boolean rounded = WhiteRoundedUi.active();
        boolean unavailable = transfer != null && transfer.stage() == ModelTransferProgress.Stage.UNAVAILABLE;
        int center = x + width / 2;
        if (transfer != null && transfer.totalBytes() > 0) {
            int labelY = y + height - font.lineHeight - 3;
            int mosaicTop = y + font.lineHeight + 3;
            TransferMosaic.draw(graphics, x + 3, mosaicTop, width - 6, labelY - 3 - mosaicTop, transfer, motion);
            drawCentered(graphics, font, transfer.percent() + "%", center, labelY, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : MINT, !rounded);
            if (transfer.stage() == ModelTransferProgress.Stage.PROCESSING) {
                String statusText = font.plainSubstrByWidth(status(transfer).getString(), Math.max(1, width - 4));
                drawCentered(graphics, font, statusText, center, y + 2, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : MUTED, !rounded);
            }
            return;
        }
        int ink = rounded ? (unavailable ? WhiteRoundedUi.color(WhiteRoundedUi.DANGER) : WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY)) : MUTED;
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
        String label = font.plainSubstrByWidth(compactLabel(transfer), Math.max(1, width - 4));
        drawCentered(graphics, font, label, center, top + 18, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : ink, !rounded);
    }

    private static void drawCentered(GuiGraphicsExtractor graphics, Font font, String text, int centerX, int y, int color, boolean shadow) {
        graphics.text(font, text, centerX - font.width(text) / 2, y, color, shadow);
    }

    static String compactLabel(@Nullable ModelTransferProgress transfer) {
        return transfer != null && transfer.stage() == ModelTransferProgress.Stage.RECEIVING
                ? transfer.percent() + "%" : status(transfer).getString();
    }
}
