package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.Option;
import com.elfmcys.yesstevemodel.gui.OptionRow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;

/** A configuration row that opens a related screen without creating a config value. */
public final class ActionOptionRow extends OptionRow<Object> {
    private final Runnable action;

    public ActionOptionRow(String key, Runnable action) {
        super(0, 0, 0, 22, new Option<>(key, () -> null, value -> {}));
        this.action = action;
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.text(Minecraft.getInstance().font, ">", getX() + getWidth() - 14,
                getY() + (getHeight() - 8) / 2, theme.isRounded() ? theme.accent() : theme.ink(), false);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        action.run();
    }
}
