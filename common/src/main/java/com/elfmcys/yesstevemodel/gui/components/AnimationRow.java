package com.elfmcys.yesstevemodel.gui.components;

import net.minecraft.client.input.MouseButtonEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import com.elfmcys.yesstevemodel.gui.ModernPlayerTextureScreen;
import com.elfmcys.yesstevemodel.gui.OptionRow;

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
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        boolean selected = animKey.equals(owner.currentAnimation());
        g.fill(getX(), getY(), getX() + width, getY() + height, theme.cell(selected, isHovered()));
        if (selected) g.outline(getX(), getY(), width, height, theme.accent());
        int textY = getY() + (height - 8) / 2;
        g.text(Minecraft.getInstance().font, getMessage(), getX() + 8, textY, theme.ink(), false);
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        owner.selectAnimation(animKey);
    }
}
