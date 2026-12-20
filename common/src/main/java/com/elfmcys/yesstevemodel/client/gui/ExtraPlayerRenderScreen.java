package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.config.ExtraPlayerRenderConfig;
import com.elfmcys.yesstevemodel.gpu.Pie;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

public class ExtraPlayerRenderScreen extends ModelMenuScreen {
    private int mouseStartX;
    private int mouseStartY;
    private float rotationX;
    private float rotationY;
    private boolean isDragging;
    private boolean isRightDragging;
    private int offsetX = 5;
    private int offsetY = 1;

    public ExtraPlayerRenderScreen() {
        super(Component.literal("YSM Extra Player Render Config GUI"));
        this.mouseStartX = ExtraPlayerRenderConfig.PLAYER_POS_X.get();
        this.mouseStartY = ExtraPlayerRenderConfig.PLAYER_POS_Y.get();
        this.rotationX = ExtraPlayerRenderConfig.PLAYER_SCALE.get().floatValue();
        this.rotationY = ExtraPlayerRenderConfig.PLAYER_YAW_OFFSET.get().floatValue();
        if (PauseScreenButtonBuilder.isAndroid()) {
            this.offsetX = 16;
            this.offsetY = 0;
        }
    }

    public void init() {
        clearWidgets();
        int yOffset = -30;
        if (PauseScreenButtonBuilder.isAndroid()) {
            addRenderableWidget(WhiteRoundedUi.createActionButton(this.width / 2 - 50, this.height - 35, 100, 30,
                    Component.translatable("controls.reset"), this::resetTransform, false));
            yOffset = -60;
        }
        MutableComponent hideOrShow = Component.translatable("gui.yes_steve_model.hide_or_show");
        int checkboxWidth = this.font.width(hideOrShow) + 24;
        addRenderableWidget(WhiteRoundedUi.createCheckbox(this.font, (this.width - checkboxWidth) / 2, this.height + yOffset, checkboxWidth + 20,
                hideOrShow, ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get(), true, selected -> {
                    ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.set(selected);
                    ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.save();
                }));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        extractBlurredBackground(graphics);
    }

    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        int boxLeft = this.mouseStartX;
        int boxTop = this.mouseStartY;
        int boxRight = (int) (boxLeft + this.rotationX);
        int boxBottom = (int) (boxTop + this.rotationX * 2.0f);
        guiGraphics.nextStratum();
        boolean rounded = WhiteRoundedUi.active();
        int guideColor = rounded ? WhiteRoundedUi.color(0x551A73E8) : 0x9FFFFFFF;
        guiGraphics.verticalLine(this.width / 2 - 1, -2, this.height + 2, guideColor);
        guiGraphics.horizontalLine(-2, this.width + 2, this.height / 2 - 1, guideColor);
        int frameColor = rounded ? WhiteRoundedUi.color(0x445F6368) : 0x9FFFFFFF;
        guiGraphics.verticalLine(10, -2, this.height + 2, frameColor);
        guiGraphics.verticalLine(this.width - 10, -2, this.height + 2, frameColor);
        guiGraphics.horizontalLine(-2, this.width + 2, 10, frameColor);
        guiGraphics.horizontalLine(-2, this.width + 2, this.height - 10, frameColor);
        if (rounded) {
            int boxWidth = Math.max(1, boxRight - boxLeft);
            int boxHeight = Math.max(1, boxBottom - boxTop);
            RoundedRect.fill(guiGraphics, boxLeft, boxTop, boxWidth, boxHeight, 6.0F, WhiteRoundedUi.color(0x334285F4));
            RoundedRect.outline(guiGraphics, boxLeft, boxTop, boxWidth, boxHeight, 6.0F, 1.4F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            float handleR = Math.max(5.0F, this.offsetX);
            Pie.draw(guiGraphics, boxLeft, boxTop, 0.0F, handleR, 0.0F, (float) (Math.PI * 2), WhiteRoundedUi.color(WhiteRoundedUi.ACCENT_GREEN));
            Pie.draw(guiGraphics, boxLeft, boxTop, handleR - 1.2F, handleR, 0.0F, (float) (Math.PI * 2), -1);
            Pie.draw(guiGraphics, boxRight, boxBottom, 0.0F, handleR, 0.0F, (float) (Math.PI * 2), WhiteRoundedUi.color(WhiteRoundedUi.ACCENT_BLUE));
            Pie.draw(guiGraphics, boxRight, boxBottom, handleR - 1.2F, handleR, 0.0F, (float) (Math.PI * 2), -1);
            List<FormattedCharSequence> tipLines = this.font.split(Component.translatable("gui.yes_steve_model.extra_player_render.tips"), 500);
            int maxTipWidth = 0;
            for (FormattedCharSequence line : tipLines) maxTipWidth = Math.max(maxTipWidth, this.font.width(line));
            int cardWidth = maxTipWidth + 20;
            int cardHeight = tipLines.size() * 10 + 14;
            int cardX = this.width - 12 - cardWidth;
            int cardY = 10;
            WhiteRoundedUi.drawCard(guiGraphics, cardX, cardY, cardWidth, cardHeight, 8.0F, 2, WhiteRoundedUi.frosted(-1), WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
            int tipY = cardY + 8;
            for (FormattedCharSequence line : tipLines) {
                guiGraphics.text(this.font, line, cardX + 10, tipY, WhiteRoundedUi.color(WhiteRoundedUi.INK), false);
                tipY += 10;
            }
        } else {
            guiGraphics.verticalLine(boxLeft, boxTop, boxBottom, 0xFFFF0000);
            guiGraphics.verticalLine(boxRight, boxTop, boxBottom, 0xFFFF0000);
            guiGraphics.horizontalLine(boxLeft, boxRight, boxTop, 0xFFFF0000);
            guiGraphics.horizontalLine(boxLeft, boxRight, boxBottom, 0xFFFF0000);
            guiGraphics.fillGradient(boxLeft, boxTop, boxRight, boxBottom, 0x4FFFFFFF, 0x4FFFFFFF);
            guiGraphics.fillGradient(boxLeft - this.offsetX, boxTop - this.offsetX, boxLeft + this.offsetX, boxTop + this.offsetX, 0xFF00FF9F, 0xFF00FF9F);
            guiGraphics.fillGradient(boxRight - this.offsetX, boxBottom - this.offsetX, boxRight + this.offsetX, boxBottom + this.offsetX, 0xFF00009F, 0xFF00009F);
            int tipY = 15;
            for (FormattedCharSequence line : this.font.split(Component.translatable("gui.yes_steve_model.extra_player_render.tips"), 500)) {
                guiGraphics.text(this.font, line, this.width - 15 - this.font.width(line), tipY, 0xFFFFFFFF);
                tipY += 10;
            }
        }
        if (Minecraft.getInstance().player != null && !ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get()) {
            ModelPreviewRenderer.renderPlayerOverlay(guiGraphics, Minecraft.getInstance().player, this.mouseStartX, this.mouseStartY, this.rotationX, this.rotationY, -500, this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        }
        guiGraphics.nextStratum();
        ScreenRenderHelper.renderWidgets(this, guiGraphics, mouseX, mouseY, partialTick);
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        boolean inLeftHandleX = this.mouseStartX - this.offsetX < mouseX && mouseX < this.mouseStartX + this.offsetX;
        boolean inLeftHandleY = this.mouseStartY - this.offsetX < mouseY && mouseY < this.mouseStartY + this.offsetX;
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inLeftHandleX && inLeftHandleY) {
            this.isDragging = true;
        }
        int rightHandleX = (int) (this.mouseStartX + this.rotationX);
        int rightHandleY = (int) (this.mouseStartY + this.rotationX * 2.0f);
        boolean inRightHandleX = rightHandleX - this.offsetX < mouseX && mouseX < rightHandleX + this.offsetX;
        boolean inRightHandleY = rightHandleY - this.offsetX < mouseY && mouseY < rightHandleY + this.offsetX;
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inRightHandleX && inRightHandleY) {
            this.isRightDragging = true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        this.isDragging = false;
        this.isRightDragging = false;
        return super.mouseReleased(event);
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (this.isRightDragging) {
            this.rotationX = (float) Math.min(mouseX - this.mouseStartX, (mouseY - this.mouseStartY) / 2.0d);
            return true;
        }
        if (this.isDragging) {
            this.mouseStartX = (int) mouseX;
            this.mouseStartY = (int) mouseY;
            return true;
        }
        if (button == this.offsetY) {
            this.rotationY += (float) (dragX * 2.0d);
            return true;
        }
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        if (event.shortcutKey() == InputConstants.KEYCODE_R && event.hasAltDown()) {
            resetTransform();
            return true;
        }
        return super.keyPressed(event);
    }

    private void resetTransform() {
        this.mouseStartX = 10;
        this.mouseStartY = 10;
        this.rotationX = 40.0f;
        this.rotationY = 5.0f;
    }

    @Override
    public void removed() {
        // Persist even when another screen replaces this one without calling onClose.
        ExtraPlayerRenderConfig.PLAYER_POS_X.set(Math.max(0, this.mouseStartX));
        ExtraPlayerRenderConfig.PLAYER_POS_Y.set(Math.max(0, this.mouseStartY));
        ExtraPlayerRenderConfig.PLAYER_SCALE.set(Math.clamp(this.rotationX, 8.0, 360.0));
        ExtraPlayerRenderConfig.PLAYER_YAW_OFFSET.set((double) this.rotationY);
        ExtraPlayerRenderConfig.PLAYER_POS_X.save();
        super.removed();
    }
}
