package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.config.ModelFolders;
import com.elfmcys.yesstevemodel.gui.UiIcon;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.util.Util;

public class OpenModelFolderScreen extends ModelNoticeScreen {
    private static final Component OPEN = Component.translatable("gui.yes_steve_model.open_model_folder.open");
    private static final Component GLOBAL = Component.translatable("gui.yes_steve_model.open_model_folder.global");
    private static final Component BACK = Component.translatable("gui.yes_steve_model.model.return");
    private final PlayerModelScreen parentScreen;

    public OpenModelFolderScreen(PlayerModelScreen modelScreen) {
        super("gui.yes_steve_model.open_model_folder.title", UiIcon.FOLDER_OPEN,
                Component.literal(Component.translatable("gui.yes_steve_model.open_model_folder.tips").getString().replace("§2", "")));
        this.parentScreen = modelScreen;
    }

    @Override
    protected Component footerHint() {
        return Component.translatable("gui.yes_steve_model.open_model_folder.config_hint");
    }

    @Override
    protected int extraFooterHeight(int availableWidth) {
        int required = Math.max(72, font.width(BACK) + 16) + font.width(GLOBAL) + font.width(OPEN) + 44;
        return required > availableWidth ? 26 : 0;
    }

    @Override
    protected void addActions(int x, int y, int width, int height) {
        int offset = extraFooterHeight(width);
        int backWidth = Math.max(72, font.width(BACK) + 16);
        int openWidth = Math.min(width - backWidth - 6, font.width(OPEN) + 16);
        int globalWidth = offset == 0 ? font.width(GLOBAL) + 16 : width;
        int globalX = offset == 0 ? x + width - openWidth - globalWidth - 6 : x;
        action(x, y + offset, backWidth, height, BACK, () -> minecraft.gui.setScreen(parentScreen), false);
        action(globalX, y, globalWidth, height, GLOBAL, () -> openFolder(ModelFolders.GLOBAL), false)
                .setTooltip(Tooltip.create(Component.translatable("gui.yes_steve_model.open_model_folder.global.tooltip")));
        action(x + width - openWidth, y + offset, openWidth, height, OPEN, () -> openFolder(ModelFolders.INSTANCE), true)
                .setTooltip(Tooltip.create(Component.translatable("gui.yes_steve_model.open_model_folder.open.tooltip")));
    }

    private static void openFolder(Path folder) {
        try {
            Util.getPlatform().openFile(Files.createDirectories(folder).toFile());
        } catch (IOException error) {
            YesSteveModel.LOGGER.warn("[YSM] Cannot open model folder {}", folder, error);
        }
    }
}
