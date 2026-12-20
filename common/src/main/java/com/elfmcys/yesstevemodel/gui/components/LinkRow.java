package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.ModernModelInfoScreen;
import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public final class LinkRow extends OptionRow<Object> {
    private final ModernModelInfoScreen owner;
    private final String label;
    private final String url;
    private List<FormattedCharSequence> urlLines = List.of();
    private Component nameComponent;

    public LinkRow(ModernModelInfoScreen owner, String label, String url) {
        super(0, 0, 0, 20, null);
        this.owner = owner;
        this.label = label;
        this.url = url;
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        String key = "gui.yes_steve_model.url." + label;
        nameComponent = Language.getInstance().has(key) ? Component.translatable(key) : Component.literal(label);
        Font font = Minecraft.getInstance().font;
        urlLines = font.width(nameComponent) + font.width(url) + 28 > width ? font.split(Component.literal(url), Math.max(1, width - 16)) : List.of();
        height = urlLines.isEmpty() ? 20 : 10 + (1 + urlLines.size()) * (font.lineHeight + 1);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        boolean hover = isHovered();
        boolean rounded = theme.isRounded();
        if (rounded) {
            WhiteRoundedUi.drawCard(g, getX(), getY(), width, height, 6.0F, 0,
                    hover ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : theme.cell(),
                    hover ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : theme.softEdge());
        } else {
            g.fill(getX(), getY(), getX() + width, getY() + height, theme.cell(false, hover));
        }

        Font font = Minecraft.getInstance().font;
        int textY = getY() + (urlLines.isEmpty() ? (height - 8) / 2 : 5);
        g.text(font, nameComponent.copy().withStyle(ChatFormatting.UNDERLINE), getX() + 8, textY,
                rounded ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : theme.ink(), false);
        if (!urlLines.isEmpty()) {
            for (FormattedCharSequence line : urlLines) {
                textY += font.lineHeight + 1;
                g.text(font, line, getX() + 8, textY, theme.muted(), false);
            }
            return;
        }

        Component urlComp = Component.literal(url);
        int urlW = font.width(urlComp);
        int urlX = Math.max(getX() + 8 + font.width(nameComponent) + 12, getX() + width - urlW - 8);
        g.text(font, urlComp, urlX, getY() + (height - 8) / 2, theme.muted(), false);
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        owner.openUrlWithConfirm(url);
    }
}
