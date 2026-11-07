package com.elfmcys.yesstevemodel.client.gui.button;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Creates a checkbox bound to the configuration shared by both client loaders. */
public final class ConfigCheckBoxForge {
    private ConfigCheckBoxForge() {
    }

    public static Checkbox create(int x, int y, String key, ModConfigSpec.BooleanValue value) {
        return Checkbox.builder(Component.translatable("gui.yes_steve_model.config." + key), Minecraft.getInstance().font)
                .pos(x, y).selected(value.get())
                .onValueChange((checkbox, selected) -> {
                    value.set(selected);
                    value.save();
                }).build();
    }
}
