package com.elfmcys.yesstevemodel.client.input;

import com.elfmcys.yesstevemodel.util.InputUtil;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.client.ClientRawInputEvent;
import com.elfmcys.yesstevemodel.api.PlatformAPI;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

public final class InputStateKey {
    private static final boolean[] keyStates = new boolean[GLFW.GLFW_KEY_LAST + 1];
    private static final boolean[] mouseStates = new boolean[GLFW.GLFW_MOUSE_BUTTON_LAST + 1];

    private InputStateKey() {}

    public static void register() {
        if (PlatformAPI.isServer()) return;
        ClientRawInputEvent.KEY_PRESSED.register((client, keyCode, scanCode, action, modifiers) -> {
            if (keyCode >= GLFW.GLFW_KEY_SPACE && keyCode < keyStates.length) {
                update(keyStates, keyCode, action);
            }
            return EventResult.pass();
        });
        ClientRawInputEvent.MOUSE_CLICKED_PRE.register((client, button, action, mods) -> {
            if (button >= 0 && button < mouseStates.length) update(mouseStates, button, action);
            return EventResult.pass();
        });
    }

    private static void update(boolean[] states, int index, int action) {
        if (action == InputConstants.RELEASE) states[index] = false;
        else if (action == InputConstants.PRESS && InputUtil.isPlayerReady()) states[index] = true;
    }

    // Model input functions use GLFW key codes and zero-based mouse buttons.
    public static boolean isModelKeyDown(int keyCode) {
        return keyCode >= GLFW.GLFW_KEY_SPACE && keyCode < keyStates.length && keyStates[keyCode];
    }

    public static boolean isModelMouseButtonDown(int button) {
        return button >= 0 && button < mouseStates.length && mouseStates[button];
    }
}
