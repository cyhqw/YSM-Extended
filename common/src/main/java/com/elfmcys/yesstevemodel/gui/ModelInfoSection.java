package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static com.elfmcys.yesstevemodel.gui.ModelInfoLayout.*;

final class ModelInfoSection extends OptionRow<Object> {
    private static final int PADDING = 4;
    private static final Identifier DEFAULT_AVATAR = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/default_avatar.png");
    private final ModernModelInfoScreen owner;
    private final Consumer<ModelInfoLayout> compose;
    private final Set<Integer> expanded = new HashSet<>();
    private ModelInfoLayout layout;
    private Button copied;
    private long copiedUntil;

    ModelInfoSection(ModernModelInfoScreen owner, Consumer<ModelInfoLayout> compose) {
        super(0, 0, 0, 0, null);
        this.owner = owner;
        this.compose = compose;
    }

    private record Metrics(Font font) implements Text {
        private Component styled(String value, boolean bold) {
            return bold ? Component.literal(value).withStyle(ChatFormatting.BOLD) : Component.literal(value);
        }

        @Override public int width(String value, boolean bold) {
            return font.width(styled(value, bold));
        }

        @Override public String ellipsize(String value, int width) {
            if (width < font.width("…")) return "";
            return font.plainSubstrByWidth(value, width - font.width("…")) + "…";
        }

        @Override public List<FormattedCharSequence> split(String value, int width, boolean bold) {
            return font.split(styled(value, bold), width);
        }
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        Font font = Minecraft.getInstance().font;
        layout = new ModelInfoLayout(width - 2 * PADDING, font.lineHeight + 1, new Metrics(font), expanded,
                message("expand").getString(), message("collapse").getString());
        compose.accept(layout);
        // Separate cards already provide spacing in place of the summary's trailing rule.
        int contentHeight = layout.cards.isEmpty() && !layout.rules.isEmpty() ? layout.rules.getFirst().y() : layout.height;
        height = contentHeight + 2 * PADDING;
        copied = null;
    }

    private static Component message(String key) {
        return Component.translatable("gui.yes_steve_model.model_info." + key);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (layout == null) return;
        Font font = Minecraft.getInstance().font;
        theme.drawPanelCard(g, getX(), getY(), getWidth(), getHeight());
        int x = getX() + PADDING, y = getY() + PADDING;
        int accent = accentColor();
        double localMouseX = mouseX - x;
        double localMouseY = mouseY - y;
        boolean hoveredSelf = owner.hoveredRow == this;
        Card hoveredCard = hoveredSelf ? layout.cardAt(localMouseX, localMouseY) : null;
        Button hoveredButton = hoveredSelf ? layout.buttonAt(localMouseX, localMouseY) : null;

        if (hoveredCard != null && hoveredCard.index() >= 0 && visible(hoveredCard.y(), hoveredCard.height())) {
            drawHoverWash(g, x + hoveredCard.x(), y + hoveredCard.y(), hoveredCard.width(), hoveredCard.height());
        }

        int ruleColor = theme.isRounded() ? WhiteRoundedUi.withAlpha(theme.softEdge(), 0.55f) : theme.softEdge();
        for (Rule rule : layout.rules) {
            if (layout.cards.isEmpty() || !visible(rule.y(), rule.height())) continue;
            int left = x + rule.x(), top = y + rule.y();
            g.fill(left, top, left + rule.width(), top + rule.height(), ruleColor);
        }

        for (Portrait portrait : layout.portraits) {
            if (!visible(portrait.y(), AVATAR)) continue;
            drawPortrait(g, x + portrait.x(), y + portrait.y(), portrait.index());
        }

        for (Line line : layout.lines) {
            int lineH = line.ink() == Ink.DISPLAY ? Math.round(layout.lineHeight * TITLE_SCALE) : layout.lineHeight;
            if (!visible(line.y(), lineH)) continue;
            if (line.ink() == Ink.DISPLAY) {
                g.pose().pushMatrix();
                g.pose().translate(x + line.x(), y + line.y());
                g.pose().scale(TITLE_SCALE, TITLE_SCALE);
                g.text(font, line.text(), 0, 0, theme.ink(), !theme.isRounded());
                g.pose().popMatrix();
                continue;
            }
            int color = switch (line.ink()) {
                case ROLE -> accent;
                case SECONDARY -> theme.muted();
                case DISPLAY, TITLE, BODY -> theme.ink();
            };
            g.text(font, line.text(), x + line.x(), y + line.y(), color, !theme.isRounded());
        }

        for (Button button : layout.buttons) {
            if (visible(button.y(), BUTTON_HEIGHT)) drawButton(g, font, button, hoveredButton == button, accent, mouseX, mouseY);
        }
    }

    private int accentColor() {
        return theme.isRounded() ? WhiteRoundedUi.MODERN_ACCENT_BLUE : theme.accent();
    }

    private int successColor() {
        return theme.isRounded() ? WhiteRoundedUi.MODERN_SUCCESS : 0xFF6EE7B7;
    }

    private int successFillColor() {
        return theme.isRounded() ? 0x3334D399 : 0xFF1E3A2A;
    }

    private void drawHoverWash(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (theme.isRounded()) {
            RoundedRect.fill(g, x, y, w, h, 5.0f, theme.softEdge());
        } else {
            g.fill(x, y, x + w, y + h, theme.control());
        }
    }

    private void drawPortrait(GuiGraphicsExtractor g, int px, int py, int index) {
        g.fill(px, py, px + AVATAR, py + AVATAR, theme.toolbar());
        IResourceLocatable texture = owner.avatarAt(index);
        Identifier avatar = texture == null ? DEFAULT_AVATAR : texture.getResourceLocation().orElse(DEFAULT_AVATAR);
        g.blit(RenderPipelines.GUI_TEXTURED, avatar, px, py, 0, 0, AVATAR, AVATAR, 64, 64, 64, 64);
        int edge = theme.isRounded() ? WhiteRoundedUi.withAlpha(theme.softEdge(), 0.65f) : theme.softEdge();
        g.outline(px - 1, py - 1, AVATAR + 2, AVATAR + 2, edge);
    }

    private boolean visible(int y, int h) {
        int top = getY() + PADDING + y;
        return top < owner.rowAreaBottom && top + h > owner.rowAreaTop;
    }

    private void drawButton(GuiGraphicsExtractor g, Font font, Button button, boolean hover, int accent, int mouseX, int mouseY) {
        int x = getX() + PADDING + button.x(), y = getY() + PADDING + button.y(), w = button.width();
        Action action = button.action();
        boolean toggle = action.kind() == Kind.EXPAND || action.kind() == Kind.COLLAPSE;
        boolean justCopied = !toggle && button == copied && Util.getMillis() < copiedUntil;
        int color = justCopied ? successColor() : (hover || toggle ? accent : theme.ink());

        if (!toggle || hover) {
            int fill;
            if (justCopied) {
                fill = successFillColor();
            } else if (hover) {
                fill = theme.isRounded() ? WhiteRoundedUi.withAlpha(theme.primary(), 0.24f) : theme.selected();
            } else {
                fill = theme.isRounded() ? WhiteRoundedUi.withAlpha(theme.control(), 0.50f) : theme.control();
            }
            if (theme.isRounded()) {
                RoundedRect.pill(g, x, y, w, BUTTON_HEIGHT, fill);
                if (hover || justCopied) {
                    int border = justCopied ? successColor() : WhiteRoundedUi.withAlpha(accent, 0.65f);
                    RoundedRect.pillOutline(g, x, y, w, BUTTON_HEIGHT, 0.8f, border);
                }
            } else {
                g.fill(x, y, x + w, y + BUTTON_HEIGHT, fill);
                if (hover || justCopied) {
                    g.outline(x, y, w, BUTTON_HEIGHT, justCopied ? successColor() : accent);
                }
            }
        }
        int textY = y + (BUTTON_HEIGHT - 9) / 2 + 1;
        g.text(font, button.label(), x + 5, textY, color, !theme.isRounded());
        UiIcon icon = justCopied ? UiIcon.CHECK : switch (action.kind()) {
            case OPEN -> UiIcon.OPEN;
            case COPY -> UiIcon.COPY;
            case EXPAND -> UiIcon.CHEVRON_DOWN;
            case COLLAPSE -> UiIcon.CHEVRON_UP;
        };
        icon.draw(g, x + w - 12, y + (BUTTON_HEIGHT - 10) / 2, 10, color);
        if (hover && toggle && !button.label().equals(action.label())) {
            g.setTooltipForNextFrame(font, Component.literal(action.label()), mouseX, mouseY);
        } else if (hover && !toggle) {
            Component tooltip = justCopied ? message("copied") :
                    Component.literal(action.label() + "\n" + action.value()).append("\n")
                            .append(message(action.kind() == Kind.COPY ? "copy" : "open"));
            g.setTooltipForNextFrame(font, font.split(tooltip, Math.max(1, Math.min(240, owner.width - 24))), mouseX, mouseY);
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (layout == null) return;
        Button button = layout.buttonAt(event.x() - getX() - PADDING, event.y() - getY() - PADDING);
        if (button == null) return;
        Action action = button.action();
        switch (action.kind()) {
            case OPEN -> owner.openUrlWithConfirm(action.value());
            case COPY -> {
                Minecraft.getInstance().keyboardHandler.setClipboard(action.value());
                copied = button;
                copiedUntil = Util.getMillis() + 1400;
            }
            case EXPAND, COLLAPSE -> {
                if (action.kind() == Kind.EXPAND) expanded.add(button.index());
                else expanded.remove(button.index());
                owner.layoutActiveRows();
            }
        }
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {}
}
