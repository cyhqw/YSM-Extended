package com.elfmcys.yesstevemodel.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Compatibility entry point: model management lives inside the character selector. */
public final class ModelBlacklistScreen {
    private ModelBlacklistScreen() {}
    public static void open(Screen parent) {
        PlayerModelScreen selector = parent instanceof PlayerModelScreen existing ? existing : new PlayerModelScreen();
        Minecraft.getInstance().gui.setScreen(selector);
        selector.enterModelDisableMode();
    }
}
