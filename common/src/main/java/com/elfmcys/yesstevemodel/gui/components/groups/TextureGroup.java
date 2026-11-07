package com.elfmcys.yesstevemodel.gui.components.groups;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

public final class TextureGroup extends CategoryGroup {
    public TextureGroup() {
        super("_textures");
    }

    @Override
    public Component getTitle() {
        String key = "gui.yes_steve_model.animation.category._textures";
        if (Language.getInstance().has(key)) return Component.translatable(key);
        return Component.literal("Textures");
    }
}
