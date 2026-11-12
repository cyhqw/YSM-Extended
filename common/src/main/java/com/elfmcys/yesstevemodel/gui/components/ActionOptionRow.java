package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.Option;
import com.elfmcys.yesstevemodel.gui.OptionRow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** A configuration row that opens a related screen without creating a config value. */
public final class ActionOptionRow extends OptionRow<Object> {
    private final Runnable action;

    public ActionOptionRow(String key, Runnable action) {
        super(0, 0, 0, 22, new Option<>(key, () -> null, value -> {}));
        this.action = action;
    }

    @Override
    protected void renderControl(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.drawString(Minecraft.getInstance().font, ">", getX() + getWidth() - 14,
                getY() + (getHeight() - 8) / 2, -1, false);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        action.run();
    }
}
