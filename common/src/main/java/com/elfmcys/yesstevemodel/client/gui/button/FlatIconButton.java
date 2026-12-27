package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.client.gui.ISpecialWidget;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

public class FlatIconButton extends AbstractWidget implements ISpecialWidget {
    private final int headerHeight;

    public FlatIconButton(int x, int y, int headerHeight, Component component) {
        super(x, y, 115, 15, component);
        this.headerHeight = headerHeight;
    }

    public void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (WhiteRoundedUi.active()) {
            WhiteRoundedUi.drawCard(guiGraphics, getX(), getY(), getWidth(), headerHeight, 6.0F, 0,
                    WhiteRoundedUi.SURFACE_CARD, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT));
            Font font = Minecraft.getInstance().font;
            guiGraphics.text(font, getMessage(), getX() + 6, getY() + 3, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY), false);
        } else {
            guiGraphics.fill(getX(), getY(), getX() + getWidth(), getY() + headerHeight, 0xEF434242);
            extractScrollingStringOverContents(guiGraphics.textRendererForWidget(this, HoveredTextEffects.NONE), getMessage(), 2);
        }
    }

    public void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
