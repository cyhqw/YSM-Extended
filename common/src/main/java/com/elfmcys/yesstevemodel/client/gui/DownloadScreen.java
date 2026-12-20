package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.gui.button.FlatColorButton;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;

public class DownloadScreen extends ModelMenuScreen {
    private final PlayerModelScreen parentScreen;
    private int guiLeft;
    private int guiTop;

    public DownloadScreen(PlayerModelScreen modelScreen) {
        super(Component.literal("YSM Config GUI"));
        this.parentScreen = modelScreen;
    }

    public void init() {
        this.guiLeft = (this.width - 420) / 2;
        this.guiTop = (this.height - 235) / 2;
        addRenderableWidget(new FlatColorButton(this.guiLeft + 5, this.guiTop, 80, 18, Component.translatable("gui.yes_steve_model.model.return"), button -> {
            Minecraft.getInstance().gui.setScreen(this.parentScreen);
        }));
    }

    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        String message = "Coming Soooooooooooooooooooooooooon™";
        if (WhiteRoundedUi.active()) {
            WhiteRoundedUi.drawDialogSurface(guiGraphics, this.guiLeft - 6, this.guiTop - 10, 432, 255, 12.0F);
            guiGraphics.text(this.font, message, (this.width - this.font.width(message)) / 2, this.height / 2 - 5, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY), false);
        } else {
            guiGraphics.centeredText(this.font, message, this.width / 2, this.height / 2 - 5, 0xFF000000 | TextColor.DARK_RED.getValue());
        }
        ScreenRenderHelper.renderWidgets(this, guiGraphics, mouseX, mouseY, partialTick);
    }
}
