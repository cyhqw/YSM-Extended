package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.api.client.HudOverlay;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientModelManager.SyncState;
import com.elfmcys.yesstevemodel.client.ModelTransferProgress;
import com.elfmcys.yesstevemodel.client.gui.ModelSyncProgressBar;
import com.elfmcys.yesstevemodel.client.gui.ModelTransferIndicator;
import com.elfmcys.yesstevemodel.config.LoadingStateConfig;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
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
        if (LoadingStateConfig.DISABLE_LOADING_STATE_SCREEN.get()) {
            syncProgressBar.reset();
            displayedLoadStarted = 0L;
            return;
        }

        int textX;
        int textY;
        int barX;
        int barY;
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
        long visibleNanos = loadingFadeElapsed(transfer == null && (state == SyncState.IDLE || state == SyncState.LOADING));
        if (WhiteRoundedUi.active()) {
            renderWhiteRounded(guiGraphics, font, screenWidth, textY, barX, state, progress, transfer, visibleNanos);
            return;
        }

        if (transfer != null || state == SyncState.SYNCING && progress.totalModels() > 0) {
            syncProgressBar.render(guiGraphics, barX, barY, BAR_WIDTH, BAR_HEIGHT, progress, transfer, state == SyncState.IDLE, true);
        } else {
            syncProgressBar.reset();
        }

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
        int textWidth = font.width(textComponent);
        int drawX = switch (LoadingStateConfig.LOADING_STATE_POSITION.get()) {
            case TOP_LEFT, BOTTOM_LEFT -> baseX;
            case TOP_CENTER, BOTTOM_CENTER -> (screenWidth - textWidth) / 2;
            case TOP_RIGHT, BOTTOM_RIGHT -> baseX - textWidth;
        };
        guiGraphics.text(font, textComponent, drawX, textY, color);
    }

    private void renderWhiteRounded(GuiGraphicsExtractor guiGraphics, Font font, int screenWidth, int textY, int barX,
                                    SyncState state, ClientModelManager.RemoteSyncProgress progress, ModelTransferProgress transfer, long visibleNanos) {
        boolean showSyncBar = transfer != null || state == SyncState.SYNCING && progress.totalModels() > 0;
        boolean showLoadingBar = visibleNanos > 0L && !showSyncBar;
        if (!showSyncBar && !showLoadingBar && state == SyncState.IDLE) {
            syncProgressBar.reset();
            return;
        }
        float opacity = showLoadingBar && state == SyncState.IDLE ? Math.min(1.0f, (float) visibleNanos / LOADING_FADE_NANOS) : 1.0f;
        if (ARGB.as8BitChannel(opacity) < 4) {
            return;
        }

        Component title = Component.translatable("gui.yes_steve_model.sync_hint.title");
        String subLine = "";
        Component badge;
        int badgeColor;
        if (transfer != null) {
            badge = ModelTransferIndicator.status(transfer);
            badgeColor = WhiteRoundedUi.PRIMARY;
            subLine = font.plainSubstrByWidth(transfer.modelId(), BAR_WIDTH);
        } else {
            badge = switch (state) {
                case WAITING -> Component.translatable("gui.yes_steve_model.sync_hint.waiting");
                case LOADING, IDLE -> Component.translatable("gui.yes_steve_model.sync_hint.loading");
                case PREPARING -> Component.translatable("gui.yes_steve_model.sync_hint.preparing");
                case SYNCING -> progress.syncedModels() == 0
                        ? Component.translatable("gui.yes_steve_model.sync_hint.syncing")
                        : Component.literal(progress.syncedModels() + "/" + progress.totalModels());
            };
            badgeColor = switch (state) {
                case WAITING -> WhiteRoundedUi.ACCENT_BLUE;
                case LOADING, IDLE -> WhiteRoundedUi.WARNING_DARK;
                case PREPARING -> WhiteRoundedUi.PRIMARY;
                case SYNCING -> progress.syncedModels() == 0 ? WhiteRoundedUi.DANGER : WhiteRoundedUi.SUCCESS;
            };
            if (state == SyncState.PREPARING || state == SyncState.SYNCING) {
                String detail = ClientModelManager.remoteSyncProgressStatus();
                if (!detail.isEmpty()) {
                    subLine = font.plainSubstrByWidth(detail, BAR_WIDTH);
                }
            }
        }

        int line1Width = font.width(title) + font.width(badge);
        int contentWidth = Math.max(BAR_WIDTH, Math.max(line1Width, font.width(subLine)));
        int cardWidth = contentWidth + 16;
        int cardHeight = (subLine.isEmpty() ? 22 : 32) + (!showSyncBar && !showLoadingBar ? 4 : 12);
        int cardX = switch (LoadingStateConfig.LOADING_STATE_POSITION.get()) {
            case TOP_LEFT, BOTTOM_LEFT -> Math.max(6, barX - 4);
            case TOP_CENTER, BOTTOM_CENTER -> (screenWidth - cardWidth) / 2;
            case TOP_RIGHT, BOTTOM_RIGHT -> Math.min(screenWidth - cardWidth - 6, barX + BAR_WIDTH - cardWidth + 4);
        };
        int cardY = Math.max(6, textY - 5);
        WhiteRoundedUi.drawCard(guiGraphics, cardX, cardY, cardWidth, cardHeight, 8.0f, 2,
                WhiteRoundedUi.withAlpha(WhiteRoundedUi.frosted(-1), opacity),
                WhiteRoundedUi.withAlpha(WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE), opacity));

        int contentX = cardX + 8;
        int contentY = cardY + 7;
        guiGraphics.text(font, title, contentX, contentY, WhiteRoundedUi.withAlpha(WhiteRoundedUi.color(WhiteRoundedUi.INK), opacity), false);
        guiGraphics.text(font, badge, contentX + font.width(title), contentY, WhiteRoundedUi.withAlpha(WhiteRoundedUi.color(badgeColor), opacity), false);
        contentY += 11;
        if (!subLine.isEmpty()) {
            guiGraphics.text(font, subLine, contentX, contentY, WhiteRoundedUi.withAlpha(WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY), opacity), false);
            contentY += 10;
        }

        if (showSyncBar) {
            syncProgressBar.render(guiGraphics, contentX, contentY + 2, cardWidth - 16, 6, progress, transfer, state == SyncState.IDLE, true);
        } else {
            syncProgressBar.reset();
            if (showLoadingBar) {
                WhiteRoundedUi.drawIndeterminateBar(guiGraphics, contentX, contentY + 2, cardWidth - 16, 5, TimeUnit.NANOSECONDS.toMillis(visibleNanos), opacity);
            }
        }
    }
}
