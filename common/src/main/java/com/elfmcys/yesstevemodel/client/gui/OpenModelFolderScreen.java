package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public class OpenModelFolderScreen extends ModelMenuScreen {
    private final PlayerModelScreen parentScreen;

    public OpenModelFolderScreen(PlayerModelScreen modelScreen) {
        super(Component.literal("Open Model Folder"));
        this.parentScreen = modelScreen;
    }

    public void init() {
        int x = (this.width - 310) / 2;
        int y = this.height / 2 + 60;
        clearWidgets();
        addRenderableWidget(WhiteRoundedUi.createActionButton(x, y, 150, 20, Component.translatable("gui.yes_steve_model.open_model_folder.open"),
                () -> Blaze3D.openPath(LocalModelRepository.CUSTOM), true));
        addRenderableWidget(WhiteRoundedUi.createActionButton(x + 160, y, 150, 20, Component.translatable("gui.yes_steve_model.model.return"),
                () -> Minecraft.getInstance().gui.setScreen(this.parentScreen), false));
    }

    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        if (WhiteRoundedUi.active()) {
            WhiteRoundedUi.drawDialogSurface(guiGraphics, (this.width - 436) / 2, this.height / 2 - 98, 436, 196, 12.0F);
            guiGraphics.textWithWordWrap(this.font, Component.translatable("gui.yes_steve_model.open_model_folder.tips"), (this.width - 400) / 2,
                    this.height / 2 - 80, 400, WhiteRoundedUi.color(WhiteRoundedUi.INK), false);
        } else {
            guiGraphics.textWithWordWrap(this.font, Component.translatable("gui.yes_steve_model.open_model_folder.tips"), (this.width - 400) / 2,
                    this.height / 2 - 80, 400, -1);
        }
        ScreenRenderHelper.renderWidgets(this, guiGraphics, mouseX, mouseY, partialTick);
    }
}
