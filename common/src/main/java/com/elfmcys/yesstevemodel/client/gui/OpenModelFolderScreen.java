package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;


public class OpenModelFolderScreen extends ModelMenuScreen {

    private final PlayerModelScreen parentScreen;

    public OpenModelFolderScreen(PlayerModelScreen modelScreen) {
        super(Component.literal("Open Model Folder"));
        this.parentScreen = modelScreen;
    }

    public void init() {
        int x = (this.width - 310) / 2;
        int y = (this.height / 2) + 60;
        clearWidgets();
        addRenderableWidget(Button.builder(Component.translatable("gui.yes_steve_model.open_model_folder.open"), button -> {
            Blaze3D.openPath(LocalModelRepository.CUSTOM);
        }).bounds(x, y, 150, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.yes_steve_model.model.return"), button2 -> {
            Minecraft.getInstance().gui.setScreen(this.parentScreen);
        }).bounds(x + 160, y, 150, 20).build());
    }

    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        guiGraphics.textWithWordWrap(this.font, Component.translatable("gui.yes_steve_model.open_model_folder.tips"), (this.width - 400) / 2, (this.height / 2) - 80, 400, 0xFFFFFFFF);
        ScreenRenderHelper.renderWidgets(this, guiGraphics, mouseX, mouseY, partialTick);
    }
}
