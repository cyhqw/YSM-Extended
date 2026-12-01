package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ModelTransferProgress;
import com.elfmcys.yesstevemodel.client.gui.ModelTransferIndicator;
import com.elfmcys.yesstevemodel.config.LoadingStateConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Util;
import com.elfmcys.yesstevemodel.api.client.HudOverlay;

public class ModelSyncStateOverlay implements HudOverlay {

    private static final int BAR_WIDTH = 150;
    private static final int BAR_HEIGHT = 10;
    private static final int BAR_BG = 0xFF555555;

    private static float animatedProgress = 0.0f;
    private static long lastFrameNanos = 0L;

    @Override
    public void render(GuiGraphicsExtractor guiGraphics, Font font, float partialTick, int screenWidth, int screenHeight) {
        int textX;
        int textY;
        int barX;
        int barY;

        if (LoadingStateConfig.DISABLE_LOADING_STATE_SCREEN.get().booleanValue()) {
            return;
        }

        switch (LoadingStateConfig.LOADING_STATE_POSITION.get()) {
            case TOP_LEFT:
                textX = 10;
                textY = 10;
                barX = 10;
                barY = 34;
                break;
            case TOP_CENTER:
                textX = screenWidth / 2;
                textY = 10;
                barX = (screenWidth - 150) / 2;
                barY = 34;
                break;
            case TOP_RIGHT:
                textX = screenWidth - 10;
                textY = 10;
                barX = (screenWidth - 10) - 150;
                barY = 34;
                break;
            case BOTTOM_LEFT:
                textX = 10;
                textY = screenHeight - 42;
                barX = 10;
                barY = (screenHeight - 8) - 10;
                break;
            case BOTTOM_CENTER:
                textX = screenWidth / 2;
                textY = screenHeight - 97;
                barX = (screenWidth - 150) / 2;
                barY = (screenHeight - 63) - 10;
                break;
            case BOTTOM_RIGHT:
                textX = screenWidth - 10;
                textY = screenHeight - 42;
                barX = (screenWidth - 10) - 150;
                barY = (screenHeight - 8) - 10;
                break;
            default:
                textX = screenWidth / 2;
                textY = 10;
                barX = (screenWidth - 150) / 2;
                barY = 34;
                break;
        }

        ModelTransferProgress transfer = ClientModelManager.currentTransfer();
        if (transfer != null) {
            renderSyncText(font, guiGraphics, Component.translatable("gui.yes_steve_model.sync_hint.title")
                    .append(ModelTransferIndicator.status(transfer).withStyle(ChatFormatting.AQUA)), textX, textY, screenWidth);
            String model = font.plainSubstrByWidth(transfer.modelId(), screenWidth - 20);
            renderSyncText(font, guiGraphics, Component.literal(model), textX, textY + 10, screenWidth);
            resetAnimation();
            drawBar(guiGraphics, barX, barY, transfer.fraction(), 0xFF3ABBC5,
                    transfer.stage() == ModelTransferProgress.Stage.RECEIVING);
            return;
        }

        ClientModelManager.SyncStatus syncStatus = ClientModelManager.getSyncStatus();
        String detail = syncStatus.getCurrentState() == ClientModelManager.SyncState.PREPARING
                || syncStatus.getCurrentState() == ClientModelManager.SyncState.SYNCING
                ? ClientModelManager.remoteSyncProgressStatus() : "";

        if (syncStatus.getCurrentState() == ClientModelManager.SyncState.IDLE) {
            int pendingModelCount = ClientModelManager.getPendingModelCount();
            if (pendingModelCount > 0) {
                int loadedModelCount = ClientModelManager.getCatalogSize();
                int totalModelCount = loadedModelCount + pendingModelCount;
                MutableComponent loadingText = Component.translatable("gui.yes_steve_model.sync_hint.title").append(Component.translatable("gui.yes_steve_model.sync_hint.loading_models", pendingModelCount, totalModelCount).withStyle(ChatFormatting.YELLOW));
                renderSyncText(font, guiGraphics, loadingText, textX, textY, screenWidth);
                drawAnimatedBar(guiGraphics, barX, barY, (float) loadedModelCount / totalModelCount, 0xFFFFD11A, true);
            } else {
                resetAnimation();
            }
            return;
        }

        MutableComponent prefixText = Component.translatable("gui.yes_steve_model.sync_hint.title");

        switch (syncStatus.getCurrentState()) {
            case WAITING:
                prefixText.append(Component.translatable("gui.yes_steve_model.sync_hint.waiting").withStyle(ChatFormatting.AQUA));
                resetAnimation();
                break;
            case LOADING:
                prefixText.append(Component.translatable("gui.yes_steve_model.sync_hint.loading").withStyle(ChatFormatting.GOLD));
                resetAnimation();
                break;
            case PREPARING:
                prefixText.append(Component.translatable("gui.yes_steve_model.sync_hint.preparing").withStyle(ChatFormatting.LIGHT_PURPLE));
                resetAnimation();
                break;
            case SYNCING:
                if (syncStatus.getSyncedModels() == 0) {
                    prefixText.append(Component.translatable("gui.yes_steve_model.sync_hint.syncing").withStyle(ChatFormatting.RED));
                } else {
                    prefixText.append(Component.literal(String.format("%s/%s", syncStatus.getSyncedModels(), syncStatus.getTotalModels())).withStyle(ChatFormatting.GREEN));
                }
                if (syncStatus.getTotalModels() > 0) drawAnimatedBar(guiGraphics, barX, barY,
                        (float) syncStatus.getSyncedModels() / syncStatus.getTotalModels(), 0xFF55FF55, true);
                break;
        }
        renderSyncText(font, guiGraphics, prefixText, textX, textY, screenWidth);
        if (!detail.isEmpty()) {
            renderSyncText(font, guiGraphics, Component.literal(detail).withStyle(ChatFormatting.GRAY),
                    textX, textY + 10, screenWidth);
        }
    }

    private static void drawAnimatedBar(GuiGraphicsExtractor g, int x, int y, float target, int fgColor, boolean shimmer) {
        long now = System.nanoTime();
        if (lastFrameNanos == 0L) lastFrameNanos = now;
        float dt = Math.min(0.1f, (now - lastFrameNanos) / 1.0e9f);
        lastFrameNanos = now;
        float lerp = 1.0f - (float) Math.exp(-dt * 12.0f);
        target = Math.max(0.0f, Math.min(1.0f, target));
        animatedProgress += (target - animatedProgress) * lerp;
        if (Math.abs(target - animatedProgress) < 0.001f) animatedProgress = target;
        drawBar(g, x, y, animatedProgress, fgColor, shimmer);
    }

    private static void drawBar(GuiGraphicsExtractor g, int x, int y, float progress, int fgColor, boolean shimmer) {
        g.fill(x, y, x + BAR_WIDTH, y + BAR_HEIGHT, BAR_BG);
        int fillW = Math.round(progress * BAR_WIDTH);
        if (fillW > 0) {
            g.fill(x, y, x + fillW, y + BAR_HEIGHT, fgColor);
            g.fill(x, y, x + fillW, y + 1, lighten(fgColor));
            if (shimmer && fillW > 8) {
                int shimmerX = x + (int) ((Util.getMillis() % 1400L) * fillW / 1400L);
                int shimmerW = Math.min(12, fillW - (shimmerX - x));
                if (shimmerW > 0) {
                    g.fill(shimmerX, y, shimmerX + shimmerW, y + BAR_HEIGHT, 0x50FFFFFF);
                }
            }
        }
    }

    private static int lighten(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, ((argb >> 16) & 0xFF) + 60);
        int gn = Math.min(255, ((argb >> 8) & 0xFF) + 60);
        int b = Math.min(255, (argb & 0xFF) + 60);
        return (a << 24) | (r << 16) | (gn << 8) | b;
    }

    private static void resetAnimation() {
        animatedProgress = 0.0f;
        lastFrameNanos = 0L;
    }

    private void renderSyncText(Font font, GuiGraphicsExtractor guiGraphics, MutableComponent textComponent, int baseX, int textY, int screenWidth) {
        int drawX;
        int textWidth = font.width(textComponent);

        drawX = switch (LoadingStateConfig.LOADING_STATE_POSITION.get()) {
            case TOP_LEFT, BOTTOM_LEFT -> baseX;
            case TOP_CENTER, BOTTOM_CENTER -> (screenWidth - textWidth) / 2;
            case TOP_RIGHT, BOTTOM_RIGHT -> baseX - textWidth;
        };
        guiGraphics.text(font, textComponent, drawX, textY, 0xFFFFFFFF);
    }
}
