package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.ModernPlayerTextureScreen;
import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

public final class AnimationRow extends OptionRow<Object> {
    public final String animKey;
    private final ModernPlayerTextureScreen owner;

    public AnimationRow(int x, int y, int width, int height, String animKey, ModernPlayerTextureScreen owner) {
        super(x, y, width, height, null);
        this.animKey = animKey;
        this.owner = owner;
        String i18nKey = "gui.yes_steve_model.texture.button." + animKey.replace(':', '.');
        Component label = Language.getInstance().has(i18nKey) ? Component.translatable(i18nKey) : Component.literal(animKey);
        setMessage(label);
    }

    public boolean matches(String lowerSearch) {
        return animKey.toLowerCase().contains(lowerSearch) || getMessage().getString().toLowerCase().contains(lowerSearch);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        boolean selected = animKey.equals(owner.currentAnimation());
        int ink = theme.ink();
        if (theme.isRounded()) {
            int fill = selected ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER)
                    : (isHovered() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : theme.cell());
            int border = selected ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : theme.softEdge();
            WhiteRoundedUi.drawCard(g, getX(), getY(), width, height, 6.0F, 0, fill, border);
            if (selected) ink = WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER);
        } else {
            g.fill(getX(), getY(), getX() + width, getY() + height, theme.cell(selected, isHovered()));
            if (selected) g.outline(getX(), getY(), width, height, theme.accent());
        }

        g.text(Minecraft.getInstance().font, getMessage(), getX() + 8, getY() + (height - 8) / 2, ink, false);
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        owner.selectAnimation(animKey);
    }
}
