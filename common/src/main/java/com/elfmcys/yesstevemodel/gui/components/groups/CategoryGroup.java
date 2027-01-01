package com.elfmcys.yesstevemodel.gui.components.groups;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import com.elfmcys.yesstevemodel.gui.OptionGroup;

public class CategoryGroup extends OptionGroup {
    private final String catKey;

    public CategoryGroup(String catKey) {
        super("animation_category." + catKey);
        this.catKey = catKey;
    }

    @Override
    public Component getTitle() {
        String key = "gui.yes_steve_model.animation.category." + catKey;
        if (Language.getInstance().has(key)) return Component.translatable(key);
        return Component.literal(catKey);
    }
}
