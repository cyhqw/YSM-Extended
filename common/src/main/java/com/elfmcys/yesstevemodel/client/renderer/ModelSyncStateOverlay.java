package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.api.client.HudOverlay;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientModelManager.SyncState;
import com.elfmcys.yesstevemodel.client.ModelTransferProgress;
import com.elfmcys.yesstevemodel.client.gui.ModelSyncProgressBar;
import com.elfmcys.yesstevemodel.client.gui.ModelTransferIndicator;
import com.elfmcys.yesstevemodel.config.LoadingStateConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.ARGB;

import java.util.concurrent.TimeUnit;

public class ModelSyncStateOverlay implements HudOverlay {

    private static final int BAR_WIDTH = 150;
    private static final int BAR_HEIGHT = 10;
    private static final long LOADING_DELAY_NANOS = TimeUnit.SECONDS.toNanos(3);
    private static final long LOADING_FADE_NANOS = TimeUnit.MILLISECONDS.toNanos(250);

    private final ModelSyncProgressBar syncProgressBar = new ModelSyncProgressBar();
    private long displayedLoadStarted;
    private long loadingFadeStarted;

    @Override
    public void render(GuiGraphicsExtractor guiGraphics, Font font, float partialTick, int screenWidth, int screenHeight) {
        int textX;
        int textY;
        int barX;
        int barY;

        if (LoadingStateConfig.DISABLE_LOADING_STATE_SCREEN.get().booleanValue()) {
            syncProgressBar.reset();
            displayedLoadStarted = 0L;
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
                barX = (screenWidth - BAR_WIDTH) / 2;
                barY = 34;
                break;
            case TOP_RIGHT:
                textX = screenWidth - 10;
                textY = 10;
                barX = screenWidth - 10 - BAR_WIDTH;
                barY = 34;
                break;
            case BOTTOM_LEFT:
                textX = 10;
                textY = screenHeight - 42;
                barX = 10;
                barY = screenHeight - 8 - BAR_HEIGHT;
                break;
            case BOTTOM_CENTER:
                textX = screenWidth / 2;
                textY = screenHeight - 97;
                barX = (screenWidth - BAR_WIDTH) / 2;
                barY = screenHeight - 63 - BAR_HEIGHT;
                break;
            case BOTTOM_RIGHT:
                textX = screenWidth - 10;
                textY = screenHeight - 42;
                barX = screenWidth - 10 - BAR_WIDTH;
                barY = screenHeight - 8 - BAR_HEIGHT;
                break;
            default:
                textX = screenWidth / 2;
                textY = 10;
                barX = (screenWidth - BAR_WIDTH) / 2;
                barY = 34;
                break;
        }

        SyncState state = ClientModelManager.getSyncStatus().getCurrentState();
        var progress = ClientModelManager.remoteSyncProgress();
        ModelTransferProgress transfer = ClientModelManager.currentTransfer();
        if (transfer != null || state == SyncState.SYNCING && progress.totalModels() > 0) {
            syncProgressBar.render(guiGraphics, barX, barY, BAR_WIDTH, BAR_HEIGHT,
                    progress, transfer, state == SyncState.IDLE, true);
        } else {
            syncProgressBar.reset();
        }

        long visibleNanos = loadingFadeElapsed(transfer == null && (state == SyncState.IDLE || state == SyncState.LOADING));
        if (transfer != null) {
            renderSyncText(font, guiGraphics, Component.translatable("gui.yes_steve_model.sync_hint.title")
                    .append(ModelTransferIndicator.status(transfer).withStyle(ChatFormatting.AQUA)), textX, textY, screenWidth, 0xFFFFFFFF);
            String model = font.plainSubstrByWidth(transfer.modelId(), screenWidth - 20);
            renderSyncText(font, guiGraphics, Component.literal(model), textX, textY + 10, screenWidth, 0xFFFFFFFF);
            return;
        }

        if (visibleNanos > 0L) {
            float opacity = Math.min(1.0f, (float) visibleNanos / LOADING_FADE_NANOS);
            drawLoadingBar(guiGraphics, barX, barY, visibleNanos, opacity);
            if (state == SyncState.IDLE && ARGB.as8BitChannel(opacity) >= 4) {
                MutableComponent text = Component.translatable("gui.yes_steve_model.sync_hint.title")
                        .append(Component.translatable("gui.yes_steve_model.sync_hint.loading").withStyle(ChatFormatting.GOLD));
                renderSyncText(font, guiGraphics, text, textX, textY, screenWidth, ARGB.white(opacity));
            }
        }
        if (state == SyncState.IDLE) return;

        MutableComponent prefixText = Component.translatable("gui.yes_steve_model.sync_hint.title");

        switch (state) {
            case WAITING:
                prefixText.append(Component.translatable("gui.yes_steve_model.sync_hint.waiting").withStyle(ChatFormatting.AQUA));
                break;
            case LOADING:
                prefixText.append(Component.translatable("gui.yes_steve_model.sync_hint.loading").withStyle(ChatFormatting.GOLD));
                break;
            case PREPARING:
                prefixText.append(Component.translatable("gui.yes_steve_model.sync_hint.preparing").withStyle(ChatFormatting.LIGHT_PURPLE));
                break;
            case SYNCING:
                if (progress.syncedModels() == 0) {
                    prefixText.append(Component.translatable("gui.yes_steve_model.sync_hint.syncing").withStyle(ChatFormatting.RED));
                } else {
                    prefixText.append(Component.literal(progress.syncedModels() + "/" + progress.totalModels()).withStyle(ChatFormatting.GREEN));
                }
                break;
        }
        renderSyncText(font, guiGraphics, prefixText, textX, textY, screenWidth, 0xFFFFFFFF);
        if (state == SyncState.PREPARING || state == SyncState.SYNCING) {
            String detail = ClientModelManager.remoteSyncProgressStatus();
            if (!detail.isEmpty()) {
                renderSyncText(font, guiGraphics, Component.literal(detail).withStyle(ChatFormatting.GRAY),
                        textX, textY + 10, screenWidth, 0xFFFFFFFF);
            }
        }
    }

    private long loadingFadeElapsed(boolean canShow) {
        long requestStarted = canShow ? ClientModelManager.currentModelLoadStartedNanos() : 0L;
        long now = System.nanoTime();
        if (requestStarted == 0L || now - requestStarted <= LOADING_DELAY_NANOS) {
            displayedLoadStarted = 0L;
            return 0L;
        }
        if (displayedLoadStarted != requestStarted) {
            displayedLoadStarted = requestStarted;
            loadingFadeStarted = now;
        }
        return now - loadingFadeStarted;
    }

    private static void drawLoadingBar(GuiGraphicsExtractor graphics, int x, int y, long visibleNanos, float opacity) {
        graphics.fill(x, y, x + BAR_WIDTH, y + BAR_HEIGHT, ARGB.multiplyAlpha(0xFF555555, opacity));
        int pulseWidth = BAR_WIDTH / 5;
        long cycle = TimeUnit.NANOSECONDS.toMillis(visibleNanos) % 1400L;
        int end = (int) (cycle * (BAR_WIDTH + pulseWidth) / 1400L);
        graphics.fill(x + Math.max(0, end - pulseWidth), y, x + Math.min(BAR_WIDTH, end), y + BAR_HEIGHT,
                ARGB.multiplyAlpha(0xFFFFD11A, opacity));
    }

    private void renderSyncText(Font font, GuiGraphicsExtractor guiGraphics, Component textComponent, int baseX, int textY,
                                int screenWidth, int color) {
        int drawX;
        int textWidth = font.width(textComponent);

        drawX = switch (LoadingStateConfig.LOADING_STATE_POSITION.get()) {
            case TOP_LEFT, BOTTOM_LEFT -> baseX;
            case TOP_CENTER, BOTTOM_CENTER -> (screenWidth - textWidth) / 2;
            case TOP_RIGHT, BOTTOM_RIGHT -> baseX - textWidth;
        };
        guiGraphics.text(font, textComponent, drawX, textY, color);
    }
}
