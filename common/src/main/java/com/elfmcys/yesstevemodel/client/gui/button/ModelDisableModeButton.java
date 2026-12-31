package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.client.gui.layout.GalleryStyle;
import net.minecraft.client.gui.components.Button.OnPress;

/** Entry to model disable mode, using a ban symbol. */
public final class ModelDisableModeButton extends IconButton {
    public ModelDisableModeButton(int x, int y, int width, int height, OnPress action) {
        this(x, y, width, height, action, false);
    }

    public ModelDisableModeButton(int x, int y, int width, int height, OnPress action, boolean selected) {
        this(x, y, width, height, action, selected, null);
    }

    public ModelDisableModeButton(int x, int y, int width, int height, OnPress action, boolean selected, GalleryStyle style) {
        super(x, y, width, height, UiIcon.BAN, action);
        setIconOnly();
        setSelected(selected);
        setTooltipText("gui.yes_steve_model.config.model_blacklist");
    }
}
