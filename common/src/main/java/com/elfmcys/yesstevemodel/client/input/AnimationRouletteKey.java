package com.elfmcys.yesstevemodel.client.input;

import com.elfmcys.yesstevemodel.client.wheel.RouletteSessionController;
import com.mojang.blaze3d.platform.InputConstants;
import dev.architectury.event.events.client.ClientTickEvent;
import net.minecraft.client.KeyMapping;
import com.elfmcys.yesstevemodel.api.PlatformAPI;
import com.elfmcys.yesstevemodel.api.client.KeyMappingFactory;

public final class AnimationRouletteKey {

    public static final KeyMapping KEY_ROULETTE = KeyMappingFactory.createInGameNone("key.yes_steve_model.animation_roulette.desc", InputConstants.Type.KEYBOARD, InputConstants.KEY_Z, KeyMappingFactory.CATEGORY);

    public static final KeyMapping KEY_LOCK = KeyMappingFactory.createInGameAlt("key.yes_steve_model.lock_roulette.desc", InputConstants.Type.KEYBOARD, InputConstants.KEY_L, KeyMappingFactory.CATEGORY);

    private AnimationRouletteKey() {
    }

    public static void register() {
        if (PlatformAPI.isServer()) {
            return;
        }
        ClientTickEvent.CLIENT_POST.register(RouletteSessionController::tick);
    }
}
