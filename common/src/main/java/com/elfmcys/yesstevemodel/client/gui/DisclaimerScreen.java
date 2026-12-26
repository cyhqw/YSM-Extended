package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

public class DisclaimerScreen extends ModelNoticeScreen {
    private static final Component READ = Component.translatable("gui.yes_steve_model.disclaimer.read");
    private static final Component CLOSE = Component.translatable("gui.yes_steve_model.disclaimer.close");
    private AbstractWidget checkbox;

    public DisclaimerScreen() {
        super("gui.yes_steve_model.disclaimer.title", UiIcon.SHIELD_CHECK,
                Component.translatable("gui.yes_steve_model.disclaimer.text"));
    }

    @Override
    protected int extraFooterHeight(int availableWidth) {
        return font.width(READ) + 33 + closeWidth() > availableWidth ? 22 : 0;
    }

    private int closeWidth() {
        return Math.max(72, font.width(CLOSE) + 16);
    }

    @Override
    protected void addActions(int x, int y, int width, int height) {
        boolean checked = checkbox == null ? !GeneralConfig.DISCLAIMER_SHOW.get() : WhiteRoundedUi.isChecked(checkbox);
        checkbox = WhiteRoundedUi.createCheckbox(font, x, y, 0, READ, checked, true, selected -> {});
        checkbox.setWidth(Math.min(checkbox.getWidth(), width));
        addRenderableWidget(checkbox);
        int buttonWidth = Math.min(width, closeWidth());
        action(x + width - buttonWidth, y + extraFooterHeight(width), buttonWidth, height, CLOSE, this::confirm, true);
    }

    private void confirm() {
        if (WhiteRoundedUi.isChecked(checkbox)) {
            GeneralConfig.DISCLAIMER_SHOW.set(false);
            GeneralConfig.DISCLAIMER_SHOW.save();
            minecraft.gui.setScreen(new PlayerModelScreen());
        } else {
            minecraft.gui.setScreen(null);
        }
    }
}
