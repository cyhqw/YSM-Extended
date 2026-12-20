package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Objects;

public class DisclaimerScreen extends ModelMenuScreen {
    private AbstractWidget checkbox;
    private int textY;
    private int textHeight;
    private int contentHeight;

    public DisclaimerScreen() {
        super(Component.literal("Disclaimer GUI"));
    }

    public void init() {
        clearWidgets();
        int textLines = this.font.split(Component.translatable("gui.yes_steve_model.disclaimer.text"), 400).size();
        Objects.requireNonNull(this.font);
        int contentHeight = textLines * 9 + 20 + 20 + 10 + 20;
        this.contentHeight = contentHeight;
        this.textY = (this.width - 400) / 2;
        this.textHeight = (this.height - contentHeight) / 2;
        MutableComponent readLabel = Component.translatable("gui.yes_steve_model.disclaimer.read");
        int readWidth = this.font.width(readLabel);
        this.checkbox = WhiteRoundedUi.createCheckbox(this.font, (this.width - readWidth) / 2 - (WhiteRoundedUi.active() ? 10 : 0),
                this.textHeight + contentHeight - 50, 400, readLabel, !GeneralConfig.DISCLAIMER_SHOW.get(), false, selected -> {});
        addRenderableWidget(this.checkbox);
        addRenderableWidget(WhiteRoundedUi.createActionButton((this.width - 300) / 2, this.textHeight + contentHeight - 20, 300, 20,
                Component.translatable("gui.yes_steve_model.disclaimer.close"), () -> {
                    if (WhiteRoundedUi.isChecked(this.checkbox)) {
                        GeneralConfig.DISCLAIMER_SHOW.set(false);
                        GeneralConfig.DISCLAIMER_SHOW.save();
                        Minecraft.getInstance().gui.setScreen(new PlayerModelScreen());
                    } else {
                        Minecraft.getInstance().gui.setScreen(null);
                    }
                }, true));
    }

    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        if (WhiteRoundedUi.active()) {
            WhiteRoundedUi.drawDialogSurface(guiGraphics, this.textY - 18, this.textHeight - 16, 436, this.contentHeight + 32, 12.0F);
            guiGraphics.textWithWordWrap(this.font, Component.translatable("gui.yes_steve_model.disclaimer.text"), this.textY, this.textHeight, 400,
                    WhiteRoundedUi.color(WhiteRoundedUi.INK), false);
        } else {
            guiGraphics.textWithWordWrap(this.font, Component.translatable("gui.yes_steve_model.disclaimer.text"), this.textY, this.textHeight, 400, -1);
        }
        ScreenRenderHelper.renderWidgets(this, guiGraphics, mouseX, mouseY, partialTick);
    }
}
