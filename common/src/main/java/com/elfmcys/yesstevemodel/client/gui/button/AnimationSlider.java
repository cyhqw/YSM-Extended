package com.elfmcys.yesstevemodel.client.gui.button;

import com.mojang.blaze3d.systems.RenderSystem;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelSettings;
import com.elfmcys.yesstevemodel.client.gui.ISpecialWidget;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.molang.parser.ParseException;
import java.text.DecimalFormat;
import java.util.function.DoubleConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public class AnimationSlider extends RangedSliderWidget implements ISpecialWidget {
    private static final ResourceLocation ROULETTE_TEXTURE = ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/roulette.png");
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

    @Override
    protected void applyValue() {
        changed.accept(getValue());
    }

    @Override
    public String getValueString() {
        return DECIMAL_FORMAT.format(getValue());
    }

    @Override
    public void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (displayedMessage != getMessage() || displayedWidth != width) {
            displayedMessage = getMessage();
            displayedWidth = width;
            displayText = displayedMessage.getString();
            if (minecraft.font.width(displayText) > width - 8) {
                String end = "… " + getValueString();
                displayText = minecraft.font.plainSubstrByWidth(prefix.getString(), Math.max(0, width - 8 - minecraft.font.width(end))) + end;
            }
        }

        if (WhiteRoundedUi.active()) {
            WhiteRoundedUi.drawCard(guiGraphics, getX(), getY(), width, height, 5.0F, 0,
                    isHoveredOrFocused() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : WhiteRoundedUi.SURFACE_CARD,
                    isHoveredOrFocused() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT));
            WhiteRoundedUi.drawSlider(guiGraphics, getX() + 6, getX() + width - 6, getY() + height - 3, value, isHoveredOrFocused(), active, alpha);
            guiGraphics.drawString(minecraft.font, displayText, getX() + (width - minecraft.font.width(displayText)) / 2, getY() + 1,
                    WhiteRoundedUi.withAlpha(active ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED), alpha), false);
        } else {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            guiGraphics.setColor(1, 1, 1, alpha);
            blitWithBorder(guiGraphics, ROULETTE_TEXTURE, getX(), getY(), 0, getTextureY() + 24, width, height, 200, 15, 2, 3, 2, 2);
            int handleX = getX() + (int) (value * (width - 8));
            blitWithBorder(guiGraphics, ROULETTE_TEXTURE, handleX, getY(), 0, getHandleTextureY() + 24, 8, height, 200, 15, 2, 3, 2, 2);
            guiGraphics.setColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            int color = 0xFFFFFF | Mth.ceil(alpha * 255.0F) << 24;
            guiGraphics.drawCenteredString(minecraft.font, displayText, getX() + width / 2, getY() + (height - 8) / 2, color);
        }
    }
}
