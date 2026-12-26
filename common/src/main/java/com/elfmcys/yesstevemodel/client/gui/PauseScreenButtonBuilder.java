package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.gui.button.IconButton;
import com.elfmcys.yesstevemodel.client.wheel.RouletteSessionController;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class PauseScreenButtonBuilder {
    public static boolean isAndroid() {
        return YesSteveModel.isOnAndroid();
    }

    @Nullable
    public static List<Button> createButtons(PauseScreen pauseScreen) {
        if (isAndroid()) {
            Minecraft minecraft = Minecraft.getInstance();
            Button skinButton = WhiteRoundedUi.createActionButton(pauseScreen.width / 2 - 69, pauseScreen.height - 35, 138, 30,
                    Component.translatable("gui.yes_steve_model.skin"), () -> {
                        if (GeneralConfig.DISCLAIMER_SHOW.get()) {
                            minecraft.gui.setScreen(new DisclaimerScreen());
                        } else {
                            minecraft.gui.setScreen(new PlayerModelScreen());
                        }
                    }, true);
            skinButton.setTooltip(Tooltip.create(Component.translatable("key.yes_steve_model.player_model.desc")));
            Button extraRenderButton = new IconButton(pauseScreen.width / 2 - 120, pauseScreen.height - 35, 50, 30,
                    UiIcon.SETTINGS, button -> minecraft.gui.setScreen(new ExtraPlayerRenderScreen()));
            extraRenderButton.setTooltip(Tooltip.create(Component.translatable("key.yes_steve_model.open_extra_player_render.desc")));
            Button rouletteButton = new IconButton(pauseScreen.width / 2 + 69, pauseScreen.height - 35, 50, 30,
                    UiIcon.SMILE, button -> {
                        if (minecraft.player != null) {
                            PlayerCapability.get(minecraft.player).ifPresent(cap -> RouletteSessionController.browse(cap, ""));
                        }
                    });
            rouletteButton.setTooltip(Tooltip.create(Component.translatable("key.yes_steve_model.animation_roulette.desc")));
            return List.of(skinButton, extraRenderButton, rouletteButton);
        }
        return null;
    }
}
