package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static com.elfmcys.yesstevemodel.gui.ModelInfoLayout.*;

final class ModelInfoSection extends OptionRow<Object> {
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
        // The shared scroll thumb and its hit target occupy the last four GUI units.
        layout = new ModelInfoLayout(width - 4, font.lineHeight + 1, new Metrics(font), expanded,
                message("expand").getString(), message("collapse").getString());
        compose.accept(layout);
        height = layout.height;
        copied = null;
    }

    private static Component message(String key) {
        return Component.translatable("gui.yes_steve_model.model_info." + key);
    }

    @Nullable
    Component hoveredHint(double mouseX, double scrolledMouseY) {
        if (layout == null) return null;
        Button button = layout.buttonAt(mouseX - getX(), scrolledMouseY - getY());
        if (button == null) return null;
        Action action = button.action();
        if (action.kind() == Kind.EXPAND || action.kind() == Kind.COLLAPSE) return null;
        if (button == copied && Util.getMillis() < copiedUntil) return message("copied");
        return Component.literal(action.label() + " · " + action.value());
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        if (layout == null) return;
        Font font = Minecraft.getInstance().font;
        int x = getX(), y = getY();
        int accent = accentColor();
        double localMouseX = g.mouseX() - x;
        double localMouseY = g.mouseY() - y;
        boolean hoveredSelf = owner.hoveredRow == this;
        Card hoveredCard = hoveredSelf ? layout.cardAt(localMouseX, localMouseY) : null;
        Button hoveredButton = hoveredSelf ? layout.buttonAt(localMouseX, localMouseY) : null;

        if (hoveredCard != null && hoveredCard.index() >= 0 && visible(hoveredCard.y(), hoveredCard.height())) {
            drawHoverWash(g, x + hoveredCard.x(), y + hoveredCard.y(), hoveredCard.width(), hoveredCard.height());
        }

        int ruleColor = theme.isRounded() ? WhiteRoundedUi.withAlpha(theme.softEdge(), 0.55f) : theme.softEdge();
        for (Rule rule : layout.rules) {
            if (!visible(rule.y(), rule.height())) continue;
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
                g.text(font, line.text(), 0, 0, theme.ink(), false);
                g.pose().popMatrix();
                continue;
            }
            int color = switch (line.ink()) {
                case ROLE -> accent;
                case SECONDARY -> theme.muted();
                case DISPLAY, TITLE, BODY -> theme.ink();
            };
            g.text(font, line.text(), x + line.x(), y + line.y(), color, false);
        }

        for (Button button : layout.buttons) {
            if (visible(button.y(), BUTTON_HEIGHT)) drawButton(g, font, button, hoveredButton == button, accent);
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
            RoundedRect.fill(g, x, y, w, h, 3.0f, WhiteRoundedUi.withAlpha(WhiteRoundedUi.MODERN_SURFACE_HOVER, 0.28f));
        } else {
            g.fill(x, y, x + w, y + h, WhiteRoundedUi.withAlpha(theme.cell(), 0.55f));
        }
    }

    private void drawPortrait(GuiGraphicsExtractor g, int px, int py, int index) {
        g.fill(px, py, px + AVATAR, py + AVATAR, theme.toolbar());
        IResourceLocatable texture = owner.avatarAt(index);
        Identifier avatar = texture == null ? DEFAULT_AVATAR : texture.getResourceLocation().orElse(DEFAULT_AVATAR);
        g.blit(GuiPipeline.TEXTURED, avatar, px, py, 0, 0, AVATAR, AVATAR, 64, 64, 64, 64);
        int edge = theme.isRounded() ? WhiteRoundedUi.withAlpha(theme.softEdge(), 0.65f) : theme.softEdge();
        g.outline(px - 1, py - 1, AVATAR + 2, AVATAR + 2, edge);
    }

    private boolean visible(int y, int h) {
        int top = getY() + y;
        return top < owner.rowAreaBottom && top + h > owner.rowAreaTop;
    }

    private void drawButton(GuiGraphicsExtractor g, Font font, Button button, boolean hover, int accent) {
        int x = getX() + button.x(), y = getY() + button.y(), w = button.width();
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
                RoundedRect.fill(g, x, y, w, BUTTON_HEIGHT, 2.5f, fill);
                if (hover || justCopied) {
                    int border = justCopied ? successColor() : WhiteRoundedUi.withAlpha(accent, 0.65f);
                    RoundedRect.outline(g, x, y, w, BUTTON_HEIGHT, 2.5f, 0.8f, border);
                }
            } else {
                g.fill(x, y, x + w, y + BUTTON_HEIGHT, fill);
                if (hover || justCopied) {
                    g.outline(x, y, w, BUTTON_HEIGHT, justCopied ? successColor() : accent);
                }
            }
        }
        int textY = y + (BUTTON_HEIGHT - 9) / 2 + 1;
        g.text(font, button.label(), x + 5, textY, color, false);
        int glyphX = x + w - 10;
        int glyphY = y + (BUTTON_HEIGHT - 6) / 2;
        if (justCopied) {
            drawCheckmark(g, glyphX, glyphY, color);
        } else {
            glyph(g, action.kind(), glyphX, glyphY, color);
        }
        if (hover && toggle && !button.label().equals(action.label())) {
            g.setTooltipForNextFrame(font, Component.literal(action.label()), g.mouseX(), g.mouseY());
        } else if (hover && !toggle) {
            Component tooltip = justCopied ? message("copied") :
                    Component.literal(action.label() + "\n" + action.value()).append("\n")
                            .append(message(action.kind() == Kind.COPY ? "copy" : "open"));
            g.setTooltipForNextFrame(font, font.split(tooltip, Math.max(1, Math.min(240, owner.width - 24))), g.mouseX(), g.mouseY());
        }
    }

    private static void drawCheckmark(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x, y + 3, x + 1, y + 4, color);
        g.fill(x + 1, y + 4, x + 2, y + 5, color);
        g.fill(x + 2, y + 5, x + 3, y + 6, color);
        g.fill(x + 3, y + 3, x + 4, y + 5, color);
        g.fill(x + 4, y + 2, x + 5, y + 3, color);
        g.fill(x + 5, y + 1, x + 6, y + 2, color);
    }

    private static void glyph(GuiGraphicsExtractor g, Kind kind, int x, int y, int color) {
        switch (kind) {
            case OPEN -> {
                g.fill(x + 1, y, x + 5, y + 1, color);
                g.fill(x + 4, y + 1, x + 5, y + 4, color);
                for (int i = 1; i <= 4; i++) g.fill(x + 4 - i, y + i, x + 5 - i, y + i + 1, color);
            }
            case COPY -> {
                g.outline(x, y + 2, 4, 4, color);
                g.fill(x + 2, y, x + 6, y + 1, color);
                g.fill(x + 5, y + 1, x + 6, y + 4, color);
            }
            case EXPAND, COLLAPSE -> {
                for (int i = 0; i < 5; i++) {
                    int dy = kind == Kind.EXPAND ? 3 - Math.abs(i - 2) : 1 + Math.abs(i - 2);
                    g.fill(x + i, y + dy, x + i + 1, y + dy + 2, color);
                }
            }
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (layout == null) return;
        Button button = layout.buttonAt(event.x() - getX(), event.y() - getY());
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
