package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import net.minecraft.network.chat.Component;

public class DownloadScreen extends ModelNoticeScreen {
    private final PlayerModelScreen parentScreen;

    public DownloadScreen(PlayerModelScreen modelScreen) {
        super("gui.yes_steve_model.download.title", UiIcon.DOWN,
                Component.translatable("gui.yes_steve_model.download.unavailable"));
        this.parentScreen = modelScreen;
    }

    @Override
    protected void addActions(int x, int y, int width, int height) {
        Component back = Component.translatable("gui.yes_steve_model.model.return");
        int buttonWidth = Math.min(width, Math.max(72, font.width(back) + 16));
        action(x + width - buttonWidth, y, buttonWidth, height, back, () -> minecraft.gui.setScreen(parentScreen), true);
    }
}
