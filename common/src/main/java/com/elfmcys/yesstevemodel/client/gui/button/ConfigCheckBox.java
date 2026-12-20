package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.gui.ISpecialWidget;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

public class ConfigCheckBox extends AbstractButton implements ISpecialWidget {
    private static final Identifier ROULETTE_TEXTURE = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/roulette.png");
    private final Consumer<Boolean> consumer;
    private final Component label;
    private int labelWidth = -1;
    private FormattedCharSequence displayLabel;
    private boolean isStateTriggered;

    public ConfigCheckBox(int x, int y, int width, Component component, Consumer<Boolean> consumer) {
        super(x, y, width, 12, component);
        this.label = component;
        this.consumer = consumer;
        setMessage(component);
    }

    public ConfigCheckBox(int x, int y, Component component, Consumer<Boolean> consumer) {
        this(x, y, 115, component, consumer);
    }

    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        int tint = Math.round(alpha * 255.0F) << 24 | (active ? textColor() : disabledTextColor());
        drawIndicator(guiGraphics, isStateTriggered, tint);
        Font font = Minecraft.getInstance().font;
        int labelOffset = labelOffset();
        int available = Math.max(1, getWidth() - (labelOffset + 2));
        if (available != labelWidth) {
            labelWidth = available;
            List<FormattedText> lines = font.splitIgnoringLanguage(label, available);
            FormattedText text = lines.isEmpty() ? FormattedText.EMPTY : lines.getFirst();
            if (lines.size() > 1) {
                text = FormattedText.composite(font.substrByWidth(text, Math.max(0, available - font.width("…"))), Component.literal("…"));
            }
            displayLabel = Language.getInstance().getVisualOrder(text);
        }
        guiGraphics.text(font, displayLabel, getX() + labelOffset, getY() + 2, tint, false);
    }

    protected int labelOffset() {
        return WhiteRoundedUi.active() ? 19 : 14;
    }

    protected int textColor() {
        return WhiteRoundedUi.active() ? (WhiteRoundedUi.modern() ? 0xF8FAFC : 0x202124) : 0xFFFFFF;
    }

    protected int disabledTextColor() {
        return WhiteRoundedUi.active() ? (WhiteRoundedUi.modern() ? 0x64748B : 0x9AA0A6) : 0xA1ABAF;
    }

    protected void drawIndicator(GuiGraphicsExtractor graphics, boolean checked, int tint) {
        if (WhiteRoundedUi.active()) {
            WhiteRoundedUi.drawCheckboxMark(graphics, getX() + 2, getY() + 1, 10, checked, isHighlighted(), active, alpha);
        } else {
            graphics.blit(GuiPipeline.TEXTURED, ROULETTE_TEXTURE, getX(), getY(), checked ? 128 : 0, isHighlighted() ? 12 : 0, 12, 12, 256, 256, tint);
        }
    }

    public void onPress(InputWithModifiers input) {
        isStateTriggered = !isStateTriggered;
        consumer.accept(isStateTriggered);
    }

    public void setStateTriggered(boolean triggered) {
        isStateTriggered = triggered;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
