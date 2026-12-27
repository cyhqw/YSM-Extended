package com.elfmcys.yesstevemodel.gui.components.buttons;

import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

public class FooterButton extends AbstractButton {
    private final DefaultUiTheme theme;
    private final Runnable onPress;
    private boolean primary;
    private boolean flat;
    private UiIcon icon;

    public void setIcon(UiIcon icon) { this.icon = icon; }

    public void setPrimary(boolean primary) { this.primary = primary; }
    public void setFlat(boolean flat) { this.flat = flat; }

    public FooterButton(int x, int y, int width, int height, DefaultUiTheme theme, Component label, Runnable onPress) {
        super(x, y, width, height, label);
        this.theme = theme;
        this.onPress = onPress;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        Minecraft client = Minecraft.getInstance();
        if (flat) {
            boolean highlight = active && isHoveredOrFocused();
            if (highlight) g.fill(getX(), getY(), getRight(), getBottom(), theme.control());
            int ink = primary || highlight ? WhiteRoundedUi.MODERN_ACCENT_BLUE : theme.ink();
            if (icon != null) {
                drawIcon(g, active ? ink : theme.disabledInk());
                return;
            }
            String label = WhiteRoundedUi.fitText(client.font, getMessage().getString(), width - 2);
            g.text(client.font, label, getX() + (width - client.font.width(label)) / 2,
                    getY() + (height - 8) / 2, active ? ink : theme.disabledInk(), false);
            return;
        }
        if (theme.isRounded()) {
            WhiteRoundedUi.drawPillButton(g, client.font, getX(), getY(), width, height, icon == null ? getMessage() : Component.empty(),
                    primary, active, isHoveredOrFocused(), isFocused(), alpha, theme.isRoundedConfig() ? theme.cell() : 0);
            if (icon != null) drawIcon(g, active ? theme.primary() : theme.disabledInk());
            return;
        }

        boolean highlight = active && isHoveredOrFocused();
        if (theme.isDefaultConfig()) {
            int fill = !active ? theme.cell() : highlight ? theme.selected() : theme.toolbar();
            int ink = !active ? theme.disabledInk() : primary || highlight ? theme.primary() : theme.ink();
            g.fill(getX(), getY(), getRight(), getBottom(), fill);
            if (highlight) g.outline(getX(), getY(), width, height, theme.accent());
            if (icon != null) drawIcon(g, ink);
            else {
                String label = WhiteRoundedUi.fitText(client.font, getMessage().getString(), width - 6);
                g.text(client.font, label, getX() + (width - client.font.width(label)) / 2,
                        getY() + (height - 8) / 2, ink, true);
            }
            return;
        }
        int fill = !active ? theme.cell() : primary ? (highlight ? theme.ink() : theme.primary())
                : (highlight ? theme.selected() : theme.control());
        int edge = !active ? theme.control() : primary ? fill : highlight ? theme.muted() : theme.softEdge();
        int ink = !active ? theme.disabledInk() : primary ? theme.onPrimary() : theme.ink();
        g.fill(getX(), getY(), getRight(), getBottom(), fill);
        g.outline(getX(), getY(), width, height, edge);
        if (active && isFocused() && client.getLastInputType().isKeyboard()) {
            g.outline(getX() + 2, getY() + 2, width - 4, height - 4, ink);
        }

        if (icon != null) drawIcon(g, ink);
        else g.text(client.font, getMessage(), getX() + (width - client.font.width(getMessage())) / 2, getY() + (height - 8) / 2, ink, false);
    }

    private void drawIcon(GuiGraphicsExtractor g, int ink) {
        icon.draw(g, getX() + (width - 12) / 2, getY() + (height - 12) / 2, 12, WhiteRoundedUi.withAlpha(ink, alpha));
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
