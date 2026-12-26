package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.network.chat.Component;

public class OpenModelFolderScreen extends ModelNoticeScreen {
    private final PlayerModelScreen parentScreen;

    public OpenModelFolderScreen(PlayerModelScreen modelScreen) {
        super("gui.yes_steve_model.open_model_folder.title", UiIcon.FOLDER_OPEN,
                Component.literal(Component.translatable("gui.yes_steve_model.open_model_folder.tips").getString().replace("§2", "")));
        this.parentScreen = modelScreen;
    }

    @Override
    protected void addActions(int x, int y, int width, int height) {
        Component open = Component.translatable("gui.yes_steve_model.open_model_folder.open");
        Component back = Component.translatable("gui.yes_steve_model.model.return");
        int backWidth = Math.min((width - 6) / 2, Math.max(72, font.width(back) + 16));
        int openWidth = Math.min(width - backWidth - 6, Math.max(100, font.width(open) + 16));
        action(x, y, backWidth, height, back, () -> minecraft.gui.setScreen(parentScreen), false);
        action(x + width - openWidth, y, openWidth, height, open, () -> Blaze3D.openPath(LocalModelRepository.CUSTOM), true);
    }
}
