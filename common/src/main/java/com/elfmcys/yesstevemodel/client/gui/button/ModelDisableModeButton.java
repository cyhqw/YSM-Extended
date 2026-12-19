package com.elfmcys.yesstevemodel.client.gui.button;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.gui.layout.GalleryStyle;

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
    @Override public void extractContents(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        super.extractContents(g);
        g.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, getX() + (getWidth() - 16) / 2, getY() + (getHeight() - 16) / 2,
                ICON_U, 0, 16, 16, 16, 16, 256, 256);
    }
}
