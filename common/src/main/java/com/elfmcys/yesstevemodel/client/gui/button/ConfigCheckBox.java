package com.elfmcys.yesstevemodel.client.gui.button;

import net.minecraft.client.renderer.RenderPipelines;

import net.minecraft.client.input.InputWithModifiers;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.gui.ISpecialWidget;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.locale.Language;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.Identifier;


import java.util.function.Consumer;

@Environment(EnvType.CLIENT)
public class ConfigCheckBox extends AbstractButton implements ISpecialWidget {

    private static final Identifier location = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/roulette.png");

    private final Consumer<Boolean> consumer2;

    private final Component component2;
    private int labelWidth = -1;
    private FormattedCharSequence displayLabel;

    private boolean isStateTriggered;

    public ConfigCheckBox(int x, int y, int width, Component component, Consumer<Boolean> consumer) {
        super(x, y, width, 12, component);
        this.component2 = component;
        this.consumer2 = consumer;
        setMessage(component);
    }

    public ConfigCheckBox(int x, int y, Component component, Consumer<Boolean> consumer) {
        this(x, y, 115, component, consumer);
    }

    public void extractContents(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        int tint = Math.round(alpha * 255) << 24 | (active ? 0xFFFFFF : disabledTextColor());
        drawIndicator(guiGraphics, isStateTriggered, tint);
        var font = Minecraft.getInstance().font;
        int available = Math.max(1, getWidth() - 16);
        if (available != labelWidth) {
            labelWidth = available;
            var lines = font.splitIgnoringLanguage(component2, available);
            FormattedText label = lines.isEmpty() ? FormattedText.EMPTY : lines.getFirst();
            if (lines.size() > 1) label = FormattedText.composite(font.substrByWidth(label, Math.max(0, available - font.width("…"))), Component.literal("…"));
            displayLabel = Language.getInstance().getVisualOrder(label);
        }
        guiGraphics.text(font, displayLabel, getX() + 14, getY() + 2, tint, false);
    }

    protected int disabledTextColor() { return 0xA1ABAF; }

    protected void drawIndicator(GuiGraphicsExtractor graphics, boolean checked, int tint) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, location, getX(), getY(), checked ? 128 : 0, isHoveredOrFocused() ? 12 : 0, 12, 12, 256, 256, tint);
    }

    public void onPress(InputWithModifiers input) {
        this.isStateTriggered = !this.isStateTriggered;
        this.consumer2.accept(Boolean.valueOf(this.isStateTriggered));
    }

    public void setStateTriggered(boolean triggered) {
        this.isStateTriggered = triggered;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
