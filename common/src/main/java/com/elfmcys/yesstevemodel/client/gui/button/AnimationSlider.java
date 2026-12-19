package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelSettings;
import com.elfmcys.yesstevemodel.client.gui.ISpecialWidget;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.molang.parser.ParseException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.text.DecimalFormat;
import java.util.function.DoubleConsumer;

public class AnimationSlider extends RangedSliderWidget implements ISpecialWidget {

    private static final Identifier ROULETTE_TEXTURE = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/roulette.png");

    private static final DecimalFormat DECIMAL_FORMAT = new DecimalFormat("#.##");

    private final DoubleConsumer changed;
    private Component displayedMessage;
    private int displayedWidth;
    private String displayText;

    public AnimationSlider(int x, int y, Component component, double currentValue, AnimatableEntity<?> animatableEntity, String controllerName, double stepSize, double minValue, double maxValue) {
        this(x, y, component, currentValue, stepSize, minValue, maxValue, value -> {
            try { ClientModelSettings.applyControl(animatableEntity, controllerName + "=" + value); }
            catch (ParseException error) { YesSteveModel.LOGGER.error(error); }
        });
    }

    public AnimationSlider(int x, int y, Component label, double value, double step, double min, double max, DoubleConsumer changed) {
        super(x, y, 115, 15, label, Component.empty(), min, max, value, step, 0, true);
        this.changed = changed;
    }

    @Override protected void applyValue() { changed.accept(getValue()); }

    @Override
    public String getValueString() {
        return DECIMAL_FORMAT.format(getValue());
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        Minecraft minecraft = Minecraft.getInstance();
        blitWithBorder(guiGraphics, ROULETTE_TEXTURE, getX(), getY(), 0, getTextureY() + 24, this.width, this.height, 200, 15, 2, 3, 2, 2);
        int handleX = getX() + (int) (this.value * (this.width - 8));
        blitWithBorder(guiGraphics, ROULETTE_TEXTURE, handleX, getY(), 0, getHandleTextureY() + 24, 8, this.height, 200, 15, 2, 3, 2, 2);

        int color = 16777215 | (Mth.ceil(this.alpha * 255.0f) << 24);
        if (displayedMessage != getMessage() || displayedWidth != width) {
            displayedMessage = getMessage(); displayedWidth = width; displayText = displayedMessage.getString();
            if (minecraft.font.width(displayText) > width - 8) {
                String end = "… " + getValueString();
                displayText = minecraft.font.plainSubstrByWidth(prefix.getString(), Math.max(0, width - 8 - minecraft.font.width(end))) + end;
            }
        }
        guiGraphics.centeredText(minecraft.font, displayText, getX() + this.width / 2, getY() + (this.height - 8) / 2, color);
    }
}
