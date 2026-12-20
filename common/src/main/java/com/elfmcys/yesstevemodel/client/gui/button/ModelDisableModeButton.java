package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.gui.layout.GalleryStyle;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button.OnPress;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Entry to model disable mode, using a small model-and-disable mark. */
public final class ModelDisableModeButton extends FlatColorButton {
    private static final Identifier ICON_TEXTURE = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/icon.png");
    private static final int ICON_U = 144;

    public ModelDisableModeButton(int x, int y, int width, int height, OnPress action) {
        this(x, y, width, height, action, false);
    }

    public ModelDisableModeButton(int x, int y, int width, int height, OnPress action, boolean selected) {
        this(x, y, width, height, action, selected, null);
    }

    public ModelDisableModeButton(int x, int y, int width, int height, OnPress action, boolean selected, GalleryStyle style) {
        super(x, y, width, height, Component.empty(), action);
        setSelected(selected);
        setTooltipText("gui.yes_steve_model.config.model_blacklist");
    }

    @Override
    public void extractContents(GuiGraphicsExtractor g) {
        super.extractContents(g);
        int drawX = getX() + (getWidth() - 16) / 2;
        int drawY = getY() + (getHeight() - 16) / 2;
        if (!WhiteRoundedUi.active()) {
            g.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, drawX, drawY, ICON_U, 0, 16, 16, 16, 16, 256, 256);
            return;
        }
        int tint = isSelected() ? WhiteRoundedUi.ON_PRIMARY
                : isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY);
        g.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, drawX, drawY, ICON_U, 0, 16, 16, 16, 16, 256, 256, tint);
    }
}
