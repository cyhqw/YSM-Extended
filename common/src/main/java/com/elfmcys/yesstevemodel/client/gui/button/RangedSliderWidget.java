package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.text.DecimalFormat;

public class RangedSliderWidget extends AbstractSliderButton {
    private static final Identifier SLIDER_SPRITE = Identifier.withDefaultNamespace("widget/slider");
    private static final Identifier SLIDER_HIGHLIGHTED_SPRITE = Identifier.withDefaultNamespace("widget/slider_highlighted");
    private static final Identifier HANDLE_SPRITE = Identifier.withDefaultNamespace("widget/slider_handle");
    private static final Identifier HANDLE_HIGHLIGHTED_SPRITE = Identifier.withDefaultNamespace("widget/slider_handle_highlighted");

    protected Component prefix;
    protected Component suffix;

    protected double minValue;
    protected double maxValue;
    protected double stepSize;
    protected boolean drawString;

    private final DecimalFormat format;

    public RangedSliderWidget(int x, int y, int width, int height, Component prefix, Component suffix, double minValue, double maxValue, double currentValue, double stepSize, int precision, boolean drawString) {
        super(x, y, width, height, Component.empty(), 0D);
        this.prefix = prefix;
        this.suffix = suffix;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.stepSize = Math.abs(stepSize);
        this.value = this.snapToNearest((currentValue - minValue) / (maxValue - minValue));
        this.drawString = drawString;

        if (stepSize == 0D) {
            precision = Math.min(precision, 4);
            StringBuilder builder = new StringBuilder("0");
            if (precision > 0) builder.append('.');
            while (precision-- > 0) builder.append('0');
            this.format = new DecimalFormat(builder.toString());
        } else if (Mth.equal(this.stepSize, Math.floor(this.stepSize))) {
            this.format = new DecimalFormat("0");
        } else {
            this.format = new DecimalFormat(Double.toString(this.stepSize).replaceAll("\\d", "0"));
        }

        this.updateMessage();
    }

    public RangedSliderWidget(int x, int y, int width, int height, Component prefix, Component suffix, double minValue, double maxValue, double currentValue, boolean drawString) {
        this(x, y, width, height, prefix, suffix, minValue, maxValue, currentValue, 1D, 0, drawString);
    }

    public double getValue() {
        return this.value * (maxValue - minValue) + minValue;
    }

    public void setActualValue(double value) {
        this.setValue((value - this.minValue) / (this.maxValue - this.minValue));
    }

    public void displayValue(double value) {
        this.value = this.snapToNearest((value - minValue) / (maxValue - minValue));
        this.updateMessage();
    }

    public String getValueString() {
        return this.format.format(this.getValue());
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) {
            this.canChangeValue = false;
        } else {
            InputType inputType = Minecraft.getInstance().getLastInputType();
            if (inputType == InputType.MOUSE || inputType == InputType.KEYBOARD_TAB) {
                this.canChangeValue = true;
            }
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        boolean decrease = keyCode == InputConstants.KEY_LEFT;
        if (this.canChangeValue && (decrease || keyCode == InputConstants.KEY_RIGHT)) {
            if (this.minValue > this.maxValue) decrease = !decrease;
            float direction = decrease ? -1F : 1F;
            if (this.stepSize <= 0D) this.setValue(this.value + (direction / (this.width - 8)));
            else this.setActualValue(this.getValue() + direction * this.stepSize);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected void setValue(double value) {
        double oldValue = this.value;
        this.value = this.snapToNearest(value);
        if (!Mth.equal(oldValue, this.value)) this.applyValue();
        this.updateMessage();
    }

    private double snapToNearest(double value) {
        if (this.maxValue == this.minValue) return 0.5D;
        if (stepSize <= 0D) return Math.clamp(value, 0D, 1D);
        value = Mth.lerp(Math.clamp(value, 0D, 1D), this.minValue, this.maxValue);
        value = minValue + stepSize * Math.round((value - minValue) / stepSize);
        if (this.minValue > this.maxValue) value = Math.clamp(value, this.maxValue, this.minValue);
        else value = Math.clamp(value, this.minValue, this.maxValue);
        return Mth.map(value, this.minValue, this.maxValue, 0D, 1D);
    }

    @Override
    protected void updateMessage() {
        if (this.drawString) this.setMessage(Component.literal("").append(prefix).append(this.getValueString()).append(suffix));
        else this.setMessage(Component.empty());
    }

    @Override
    protected void applyValue() {}

    protected int getTextureY() {
        int i = this.isFocused() && !this.canChangeValue ? 1 : 0;
        return i * 20;
    }

    protected int getHandleTextureY() {
        int i = !this.isHovered() && !this.canChangeValue ? 2 : 3;
        return i * 20;
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (WhiteRoundedUi.active()) {
            boolean idle = !isHoveredOrFocused() && !canChangeValue;
            WhiteRoundedUi.drawCard(guiGraphics, getX(), getY(), this.width, this.height, 6.0f, 0,
                    idle ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CARD) : WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER),
                    idle ? WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE) : WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            WhiteRoundedUi.drawSlider(guiGraphics, getX() + 6, getX() + this.width - 6, getY() + this.height - 4, this.value,
                    isHoveredOrFocused() || canChangeValue, this.active, this.alpha);
            Font font = Minecraft.getInstance().font;
            String label = getMessage().getString();
            int color = this.active ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED);
            guiGraphics.text(font, label, getX() + (this.width - font.width(label)) / 2, getY() + 2, color, false);
        } else {
            guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, isFocused() && !canChangeValue ? SLIDER_HIGHLIGHTED_SPRITE : SLIDER_SPRITE, getX(), getY(), this.width, this.height);

            int handleX = getX() + (int)(this.value * (this.width - 8));
            guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, isHoveredOrFocused() || canChangeValue ? HANDLE_HIGHLIGHTED_SPRITE : HANDLE_SPRITE, handleX, getY(), 8, this.height);

            int color = this.active ? 0xFFFFFF : 0xA0A0A0;
            extractScrollingStringOverContents(guiGraphics.textRendererForWidget(this, HoveredTextEffects.NONE), getMessage().copy().withColor(color), 2);
        }
        handleCursor(guiGraphics);
    }

    // https://github.com/MinecraftForge/MinecraftForge/blob/26.1.2/src/main/java/net/minecraftforge/client/extensions/IForgeGuiGraphicsExtractor.java#L71
    protected void blitWithBorder(GuiGraphicsExtractor guiGraphics, Identifier texture, int x, int y, int u, int v, int width, int height, int textureWidth, int textureHeight, int topBorder, int bottomBorder, int leftBorder, int rightBorder) {
        int fillerWidth = textureWidth - leftBorder - rightBorder;
        int fillerHeight = textureHeight - topBorder - bottomBorder;
        int canvasWidth = width - leftBorder - rightBorder;
        int canvasHeight = height - topBorder - bottomBorder;
        int xPasses = canvasWidth / fillerWidth;
        int remainderWidth = canvasWidth % fillerWidth;
        int yPasses = canvasHeight / fillerHeight;
        int remainderHeight = canvasHeight % fillerHeight;
        int tint = Math.round(this.alpha * 255.0f) << 24 | 0xFFFFFF;

        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, leftBorder, topBorder, 256, 256, tint);
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x + leftBorder + canvasWidth, y, u + leftBorder + fillerWidth, v, rightBorder, topBorder, 256, 256, tint);
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y + topBorder + canvasHeight, u, v + topBorder + fillerHeight, leftBorder, bottomBorder, 256, 256, tint);
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x + leftBorder + canvasWidth, y + topBorder + canvasHeight, u + leftBorder + fillerWidth, v + topBorder + fillerHeight, rightBorder, bottomBorder, 256, 256, tint);

        for (int i = 0; i < xPasses + (remainderWidth > 0 ? 1 : 0); i++) {
            int drawWidth = i == xPasses ? remainderWidth : fillerWidth;
            guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x + leftBorder + i * fillerWidth, y, u + leftBorder, v, drawWidth, topBorder, 256, 256, tint);
            guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x + leftBorder + i * fillerWidth, y + topBorder + canvasHeight, u + leftBorder, v + topBorder + fillerHeight, drawWidth, bottomBorder, 256, 256, tint);

            for (int j = 0; j < yPasses + (remainderHeight > 0 ? 1 : 0); j++) {
                int drawHeight = j == yPasses ? remainderHeight : fillerHeight;
                guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x + leftBorder + i * fillerWidth, y + topBorder + j * fillerHeight, u + leftBorder, v + topBorder, drawWidth, drawHeight, 256, 256, tint);
            }
        }

        for (int j = 0; j < yPasses + (remainderHeight > 0 ? 1 : 0); j++) {
            int drawHeight = j == yPasses ? remainderHeight : fillerHeight;
            guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y + topBorder + j * fillerHeight, u, v + topBorder, leftBorder, drawHeight, 256, 256, tint);
            guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x + leftBorder + canvasWidth, y + topBorder + j * fillerHeight, u + leftBorder + fillerWidth, v + topBorder, rightBorder, drawHeight, 256, 256, tint);
        }
    }
}
