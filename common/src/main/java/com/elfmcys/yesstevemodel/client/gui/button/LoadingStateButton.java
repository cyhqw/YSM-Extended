package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.config.LoadingStateConfig;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

public class LoadingStateButton extends Button {
    public LoadingStateButton(int x, int y) {
        super(x, y, 100, 20, Component.empty(), button -> {}, DEFAULT_NARRATION);
    }

    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        Font font = Minecraft.getInstance().font;
        boolean whiteRounded = WhiteRoundedUi.active();
        if (whiteRounded) {
            WhiteRoundedUi.drawPillButton(guiGraphics, font, getX(), getY(), width, height, getMessage(), false, active, isHighlighted(), isFocused(), alpha);
        } else {
            extractDefaultSprite(guiGraphics);
            extractDefaultLabel(guiGraphics.textRendererForWidget(this, HoveredTextEffects.NONE));
        }
        guiGraphics.text(font, Component.translatable("gui.yes_steve_model.config.loading_state_position"), getX() + 105, getY() + 6,
                whiteRounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : 0xFFFFFFFF, false);
    }

    public Component getMessage() {
        return Component.literal(LoadingStateConfig.LOADING_STATE_POSITION.get().name());
    }

    public void onPress(InputWithModifiers input) {
        LoadingStateConfig.LOADING_STATE_POSITION.set(switch (LoadingStateConfig.LOADING_STATE_POSITION.get()) {
            case TOP_LEFT -> LoadingStateConfig.Position.TOP_CENTER;
            case TOP_CENTER -> LoadingStateConfig.Position.TOP_RIGHT;
            case TOP_RIGHT -> LoadingStateConfig.Position.BOTTOM_RIGHT;
            case BOTTOM_RIGHT -> LoadingStateConfig.Position.BOTTOM_CENTER;
            case BOTTOM_CENTER -> LoadingStateConfig.Position.BOTTOM_LEFT;
            case BOTTOM_LEFT -> LoadingStateConfig.Position.TOP_LEFT;
        });
        LoadingStateConfig.LOADING_STATE_POSITION.save();
    }
}
