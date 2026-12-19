package com.elfmcys.yesstevemodel.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;

import net.minecraft.client.input.MouseButtonEvent;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.config.ExtraPlayerRenderConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;


public class ExtraPlayerRenderScreen extends ModelMenuScreen {

    private static final char RESET_KEY = 'r';

    private int mouseStartX;

    private int mouseStartY;

    private float rotationX;

    private float rotationY;

    private boolean isDragging;

    private boolean isRightDragging;

    private int offsetX;

    private int offsetY;

    public ExtraPlayerRenderScreen() {
        super(Component.literal("YSM Extra Player Render Config GUI"));
        this.isDragging = false;
        this.isRightDragging = false;
        this.offsetX = 5;
        this.offsetY = 1;
        this.mouseStartX = ExtraPlayerRenderConfig.PLAYER_POS_X.get().intValue();
        this.mouseStartY = ExtraPlayerRenderConfig.PLAYER_POS_Y.get().intValue();
        this.rotationX = ExtraPlayerRenderConfig.PLAYER_SCALE.get().floatValue();
        this.rotationY = ExtraPlayerRenderConfig.PLAYER_YAW_OFFSET.get().floatValue();
        if (PauseScreenButtonBuilder.isAndroid()) {
            this.offsetX = 16;
            this.offsetY = 0;
        }
    }

    public void init() {
        clearWidgets();
        int i = -30;
        if (PauseScreenButtonBuilder.isAndroid()) {
            addRenderableWidget(Button.builder(Component.translatable("controls.reset"), button -> {
                resetTransform();
            }).bounds((this.width / 2) - 50, this.height - 35, 100, 30).build());
            i = -60;
        }
        MutableComponent mutableComponentTranslatable = Component.translatable("gui.yes_steve_model.hide_or_show");
        int iWidth = this.font.width(mutableComponentTranslatable) + 24;
        addRenderableWidget(Checkbox.builder(mutableComponentTranslatable, this.font)
                .pos((this.width - iWidth) / 2, this.height + i)
                .selected(ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get())
                .onValueChange((checkbox, selected) -> {
                    ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.set(selected);
                    ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.save();
                })
                .build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partialTick = graphics.partialTicks();
        extractBlurredBackground(graphics);
    }

    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        int boxLeft = this.mouseStartX;
        int boxTop = this.mouseStartY;
        int boxRight = (int) (boxLeft + (this.rotationX));
        int boxBottom = (int) (boxTop + (this.rotationX * 2.0f));
        guiGraphics.nextStratum();
        guiGraphics.verticalLine((this.width / 2) - 1, -2, this.height + 2, -1610612737);
        guiGraphics.horizontalLine(-2, this.width + 2, (this.height / 2) - 1, -1610612737);
        guiGraphics.verticalLine(10, -2, this.height + 2, -1610612737);
        guiGraphics.verticalLine(this.width - 10, -2, this.height + 2, -1610612737);
        guiGraphics.horizontalLine(-2, this.width + 2, 10, -1610612737);
        guiGraphics.horizontalLine(-2, this.width + 2, this.height - 10, -1610612737);
        guiGraphics.verticalLine(boxLeft, boxTop, boxBottom, -65536);
        guiGraphics.verticalLine(boxRight, boxTop, boxBottom, -65536);
        guiGraphics.horizontalLine(boxLeft, boxRight, boxTop, -65536);
        guiGraphics.horizontalLine(boxLeft, boxRight, boxBottom, -65536);
        guiGraphics.fillGradient(boxLeft, boxTop, boxRight, boxBottom, 1342177279, 1342177279);
        guiGraphics.fillGradient(boxLeft - this.offsetX, boxTop - this.offsetX, boxLeft + this.offsetX, boxTop + this.offsetX, -16711777, -16711777);
        guiGraphics.fillGradient(boxRight - this.offsetX, boxBottom - this.offsetX, boxRight + this.offsetX, boxBottom + this.offsetX, -16777057, -16777057);
        int tipY = 15;
        for (FormattedCharSequence formattedCharSequence : this.font.split(Component.translatable("gui.yes_steve_model.extra_player_render.tips"), 500)) {
            guiGraphics.text(this.font, formattedCharSequence, (this.width - 15) - this.font.width(formattedCharSequence), tipY, 0xFFFFFFFF);
            tipY += 10;
        }
        if (Minecraft.getInstance().player != null && !ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get().booleanValue()) {
            ModelPreviewRenderer.renderPlayerOverlay(guiGraphics, Minecraft.getInstance().player, this.mouseStartX, this.mouseStartY, this.rotationX, this.rotationY, -500, this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        }
        guiGraphics.nextStratum();
        ScreenRenderHelper.renderWidgets(this, guiGraphics, mouseX, mouseY, partialTick);
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        boolean inLeftHandleX = ((double) (this.mouseStartX - this.offsetX)) < mouseX && mouseX < ((double) (this.mouseStartX + this.offsetX));
        boolean inLeftHandleY = ((double) (this.mouseStartY - this.offsetX)) < mouseY && mouseY < ((double) (this.mouseStartY + this.offsetX));
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inLeftHandleX && inLeftHandleY) {
            this.isDragging = true;
        }
        int rightHandleX = (int) (this.mouseStartX + (this.rotationX));
        int rightHandleY = (int) (this.mouseStartY + (this.rotationX * 2.0f));
        boolean inRightHandleX = ((double) (rightHandleX - this.offsetX)) < mouseX && mouseX < ((double) (rightHandleX + this.offsetX));
        boolean inRightHandleY = ((double) (rightHandleY - this.offsetX)) < mouseY && mouseY < ((double) (rightHandleY + this.offsetX));
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inRightHandleX && inRightHandleY) {
            this.isRightDragging = true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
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
        ExtraPlayerRenderConfig.PLAYER_SCALE.set(Math.clamp((double) this.rotationX, 8.0d, 360.0d));
        ExtraPlayerRenderConfig.PLAYER_YAW_OFFSET.set((double) this.rotationY);
        // All transform values share one spec, so save them together after updating each value.
        ExtraPlayerRenderConfig.PLAYER_POS_X.save();
        super.removed();
    }
}
