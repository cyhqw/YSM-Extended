package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.gui.button.FlatColorButton;
import com.elfmcys.yesstevemodel.client.upload.ModelUploadSession;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.ChatFormatting;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class ModelUploadScreen extends ModelMenuScreen implements ModelUploadSession.Listener {
    private final Screen parentScreen;
    private long lastFlashTime = 0L;
    private String error = "";
    private float displayedProgress = 0f;
    private float prevProgressTarget = -1f;

    public ModelUploadScreen(Screen parent) {
        super(Component.literal("upload"));
        this.parentScreen = parent;
    }

    private static void drawBorder(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int w, int color) {
        g.fill(x1, y1, x2, y1 + w, color);
        g.fill(x1, y2 - w, x2, y2, color);
        g.fill(x1, y1, x1 + w, y2, color);
        g.fill(x2 - w, y1, x2, y2, color);
    }

    @Override
    public void init() {
        clearWidgets();
        ModelUploadSession.addListener(this);
        addRenderableWidget(new FlatColorButton(this.width - 70, 10, 60, 18, Component.literal("Back"), button -> Minecraft.getInstance().gui.setScreen(this.parentScreen)));
    }

    @Override
    public void removed() {
        ModelUploadSession.removeListener(this);
        ModelUploadSession.clearIfTerminal();
    }

    @Override
    public void onSessionUpdate(ModelUploadSession session) {
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (paths.isEmpty()) {
            return;
        }
        this.error = "";
        this.lastFlashTime = Util.getMillis();
        Path path = paths.get(0);
        String fileName = path.getFileName().toString();
        if (!fileName.toLowerCase().endsWith(".ysm")) {
            this.error = "Invalid file type, expected .ysm";
            return;
        }
        ModelUploadSession existing = ModelUploadSession.getInstance();
        if (existing != null && !existing.isTerminal()) {
            this.error = "Upload already in progress";
            return;
        }
        byte[] data;
        try {
            data = Files.readAllBytes(path);
        } catch (IOException e) {
            this.error = "Failed to read file: " + e.getMessage();
            return;
        }
        String stem = fileName.substring(0, fileName.length() - 4);
        String modelId = stem.toLowerCase();
        if (modelId.isEmpty()) {
            this.error = "Cannot derive a valid model id from filename: " + stem;
            return;
        }
        String err = ModelUploadSession.start(modelId, data);
        if (err != null) {
            this.error = err;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        boolean rounded = WhiteRoundedUi.active();
        long sinceFlash = Util.getMillis() - this.lastFlashTime;
        if (rounded) {
            g.fill(0, 0, this.width, this.height, WhiteRoundedUi.color(0x55202124));
            int cardWidth = Math.min(440, this.width - 32);
            int cardHeight = Math.min(200, this.height - 64);
            int cardX = (this.width - cardWidth) / 2;
            int cardY = (this.height - cardHeight) / 2;
            WhiteRoundedUi.drawDialogSurface(g, cardX, cardY, cardWidth, cardHeight, 12.0F);
            int borderColor;
            float borderWidth;
            if (sinceFlash < 900L) {
                float t = 1.0f - (float) sinceFlash / 900.0f;
                borderColor = WhiteRoundedUi.lerpColor(WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE), WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY), t);
                borderWidth = 2.0f;
            } else {
                borderColor = WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE);
                borderWidth = 1.2f;
            }
            RoundedRect.outline(g, cardX + 12, cardY + 14, cardWidth - 24, cardHeight - 28, 8.0f, borderWidth, borderColor);
        } else {
            g.fill(0, 0, this.width, this.height, 0xC0000000);
            int borderColor;
            int borderWidth;
            if (sinceFlash < 900L) {
                float t = 1.0f - (float) sinceFlash / 900.0f;
                int alpha = Math.min(255, Math.max(0, (int) (255.0f * t)));
                borderColor = alpha << 24 | 0x00FFC107;
                borderWidth = 4;
            } else {
                borderColor = 0x66808080;
                borderWidth = 2;
            }
            drawBorder(g, 0, 0, this.width, this.height, borderWidth, borderColor);
        }

        ModelUploadSession session = ModelUploadSession.getInstance();
        if (session == null) {
            renderEmptyState(g);
        } else {
            renderSessionState(g, session);
        }

        if (!this.error.isEmpty()) {
            MutableComponent err = rounded ? Component.literal(this.error) : Component.literal(this.error).withStyle(ChatFormatting.RED);
            int w = this.font.width(err);
            g.text(this.font, err, (this.width - w) / 2, this.height - 60, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.DANGER) : 0xFFFFFFFF, !rounded);
        }

        ScreenRenderHelper.renderWidgets(this, g, mouseX, mouseY, partialTick);
    }

    private void renderEmptyState(GuiGraphicsExtractor guiGraphics) {
        boolean rounded = WhiteRoundedUi.active();
        MutableComponent main = Component.literal("Drag a YSM file into this window");
        MutableComponent sub = Component.literal("Require standalone ysm model file.");
        if (!rounded) {
            main.withStyle(ChatFormatting.WHITE);
            sub.withStyle(ChatFormatting.GRAY);
        }
        int cx = this.width / 2;
        int cy = this.height / 2;
        guiGraphics.pose().pushMatrix();
        guiGraphics.pose().translate(cx, cy - 14);
        float titleScale = rounded ? 1.5f : 2.0f;
        guiGraphics.pose().scale(titleScale, titleScale);
        int mainWidth = this.font.width(main);
        guiGraphics.text(this.font, main, -mainWidth / 2, 0, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : 0xFFFFFFFF, !rounded);
        guiGraphics.pose().popMatrix();
        int subWidth = this.font.width(sub);
        guiGraphics.text(this.font, sub, cx - subWidth / 2, cy + 16, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : 0xFFAAAAAA, !rounded);
        if (ModelUploadSession.hasServerLimits()) {
            MutableComponent limit = Component.literal("Size limit: " + ModelUploadSession.formatBytes(ModelUploadSession.getLastMaxTotalBytes()));
            if (!rounded) limit.withStyle(ChatFormatting.DARK_GRAY);
            int limitWidth = this.font.width(limit);
            guiGraphics.text(this.font, limit, cx - limitWidth / 2, cy + 32, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : 0xFFFFFFFF, !rounded);
        }
    }

    private void renderSessionState(GuiGraphicsExtractor guiGraphics, ModelUploadSession session) {
        boolean rounded = WhiteRoundedUi.active();
        int cx = this.width / 2;
        int cy = this.height / 2;
        MutableComponent title = Component.literal(session.getMessage());
        MutableComponent sub = Component.literal(session.getModelId());
        int titleColor;
        if (rounded) {
            titleColor = switch (session.getState()) {
                case COMPLETED -> WhiteRoundedUi.color(WhiteRoundedUi.SUCCESS);
                case FAILED -> WhiteRoundedUi.color(WhiteRoundedUi.DANGER);
                default -> WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY);
            };
        } else {
            title = title.withStyle(switch (session.getState()) {
                case COMPLETED -> ChatFormatting.GREEN;
                case FAILED -> ChatFormatting.RED;
                default -> ChatFormatting.YELLOW;
            });
            sub = sub.withStyle(ChatFormatting.GRAY);
            titleColor = 0xFFFFFFFF;
        }
        guiGraphics.text(this.font, title, cx - this.font.width(title) / 2, cy - 32, titleColor, !rounded);
        guiGraphics.text(this.font, sub, cx - this.font.width(sub) / 2, cy - 16, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : 0xFFFFFFFF, !rounded);

        int barWidth = 320;
        int barHeight = rounded ? 8 : 14;
        int barX = cx - barWidth / 2;
        int barY = cy + 6;
        float target = session.getProgress();
        if (target < this.prevProgressTarget) {
            this.displayedProgress = target;
        }
        this.prevProgressTarget = target;
        this.displayedProgress += (target - this.displayedProgress) * 0.18f;
        if (Math.abs(target - this.displayedProgress) < 0.001f) {
            this.displayedProgress = target;
        }

        int fillWidth = (int) (barWidth * this.displayedProgress);
        int fillColor;
        if (session.getState() == ModelUploadSession.State.FAILED) {
            fillColor = rounded ? WhiteRoundedUi.color(WhiteRoundedUi.DANGER) : 0xFFD23232;
        } else if (session.getState() == ModelUploadSession.State.COMPLETED) {
            fillColor = rounded ? WhiteRoundedUi.color(WhiteRoundedUi.SUCCESS) : 0xFF4CAF50;
        } else {
            fillColor = rounded ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : 0xFFFFC107;
        }

        if (rounded) {
            RoundedRect.pill(guiGraphics, barX, barY, barWidth, barHeight, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER));
            if (fillWidth > 0) {
                RoundedRect.pill(guiGraphics, barX, barY, Math.max(barHeight, fillWidth), barHeight, fillColor);
            }
        } else {
            guiGraphics.fill(barX, barY, barX + barWidth, barY + barHeight, 0xFF2A2A2A);
            if (fillWidth > 0) {
                guiGraphics.fill(barX, barY, barX + fillWidth, barY + barHeight, fillColor);
            }
            if (session.getState() == ModelUploadSession.State.UPLOADING && fillWidth > 4) {
                long now = Util.getMillis();
                int period = 1400;
                int travel = fillWidth + 40;
                int shimmerX = (int) ((float) (now % period) / period * travel) - 20;
                int shimmerWidth = 24;
                int left = barX + Math.max(0, shimmerX);
                int right = barX + Math.min(fillWidth, shimmerX + shimmerWidth);
                if (right > left) {
                    guiGraphics.fill(left, barY + 1, right, barY + barHeight - 1, 0x55FFFFFF);
                }
            }
            guiGraphics.fill(barX, barY, barX + barWidth, barY + 1, -1);
            guiGraphics.fill(barX, barY + barHeight - 1, barX + barWidth, barY + barHeight, -1);
            guiGraphics.fill(barX, barY, barX + 1, barY + barHeight, -1);
            guiGraphics.fill(barX + barWidth - 1, barY, barX + barWidth, barY + barHeight, -1);
        }

        String stat = ModelUploadSession.formatBytes(session.getSentBytes()) + " / " + ModelUploadSession.formatBytes(session.getTotalBytes());
        int statWidth = this.font.width(stat);
        guiGraphics.text(this.font, stat, cx - statWidth / 2, barY + barHeight + 8, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : 0xFFAAAAAA, !rounded);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(this.parentScreen);
    }
}
