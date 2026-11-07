package com.elfmcys.yesstevemodel.api.client.neoforge;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;

public final class KeyMappingFactoryImpl {

    private KeyMappingFactoryImpl() {
    }

    public static KeyMapping createInGameAlt(String name, InputConstants.Type type, int keyCode, KeyMapping.Category category) {
        return new KeyMapping(name, KeyConflictContext.IN_GAME, KeyModifier.ALT, type, keyCode, category);
    }

    public static KeyMapping createInGameNone(String name, InputConstants.Type type, int keyCode, KeyMapping.Category category) {
        return new KeyMapping(name, KeyConflictContext.IN_GAME, KeyModifier.NONE, type, keyCode, category);
    }

    public static boolean isActiveAndMatches(KeyMapping keyMapping, KeyEvent event) {
        if (!keyMapping.matches(event)) {
            return false;
        }
        var activeModifiers = KeyModifier.getActiveModifiers();
        KeyModifier requiredModifier = keyMapping.getKeyModifier();
        return requiredModifier == KeyModifier.NONE
                ? activeModifiers.isEmpty()
                : activeModifiers.contains(requiredModifier);
    }
}
