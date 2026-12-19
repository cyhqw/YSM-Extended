package com.elfmcys.yesstevemodel.gui.components.buttons;

import net.minecraft.client.input.InputWithModifiers;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;

public class FooterButton extends AbstractButton {
    private final DefaultUiTheme theme;
    private final Runnable onPress;
    private boolean primary;

    public void setPrimary(boolean primary) { this.primary = primary; }

    public FooterButton(int x, int y, int width, int height, DefaultUiTheme theme, Component label, Runnable onPress) {
        super(x, y, width, height, label);
        this.theme = theme;
        this.onPress = onPress;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        boolean highlight = active && isHighlighted();
        int fill = !active ? theme.cell() : primary ? (highlight ? theme.ink() : theme.primary())
                : (highlight ? theme.selected() : theme.control());
        int edge = !active ? theme.control() : primary ? fill : highlight ? theme.muted() : theme.softEdge();
        int ink = !active ? theme.disabledInk() : primary ? theme.onPrimary() : theme.ink();
        g.fill(getX(), getY(), getRight(), getBottom(), fill);
        g.outline(getX(), getY(), width, height, edge);
        var client = Minecraft.getInstance();
        if (active && isFocused() && client.getLastInputType().isKeyboard()) {
            g.outline(getX() + 2, getY() + 2, width - 4, height - 4, ink);
        }
        g.text(client.font, getMessage(), getX() + (width - client.font.width(getMessage())) / 2, getY() + (height - 8) / 2, ink, false);
    }

    @Override
    public void onPress(InputWithModifiers input) {
        if (active) onPress.run();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
