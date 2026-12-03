package com.elfmcys.yesstevemodel.client.input;

import com.elfmcys.yesstevemodel.util.InputUtil;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.client.ClientRawInputEvent;
import com.elfmcys.yesstevemodel.api.PlatformAPI;

import static com.mojang.blaze3d.platform.InputConstants.*;
import static org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_APPLICATION;
import static org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_COUNT;
import static org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_INTERNATIONAL1;
import static org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_DIVIDE;
import static org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_MINUS;
import static org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_PERIOD;
import static org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_NONUSBACKSLASH;

public class InputStateKey {

    private static final boolean[] keyStates = new boolean[SDL_SCANCODE_COUNT];

    private static final boolean[] mouseStates = new boolean[MOUSE_BUTTON_8 + 1];

    private InputStateKey() {
    }

    public static void register() {
        if (PlatformAPI.isServer()) {
            return;
        }
        ClientRawInputEvent.KEY_PRESSED.register((client, action, event) -> {
            onKeyInput(event.key(), action);
            return EventResult.pass();
        });
        ClientRawInputEvent.MOUSE_CLICKED_PRE.register((client, buttonInfo, action) -> {
            onMouseInput(buttonInfo.button(), action);
            return EventResult.pass();
        });
    }

    private static void onKeyInput(int scancode, int action) {
        if (InputUtil.isPlayerReady() && scancode > 0 && scancode < keyStates.length && action != REPEAT) {
            keyStates[scancode] = action == PRESS;
        }
    }

    private static void onMouseInput(int button, int action) {
        if (InputUtil.isPlayerReady() && MOUSE_BUTTON_LEFT <= button && button <= MOUSE_BUTTON_8) {
            mouseStates[button] = action == PRESS;
        }
    }

    public static boolean isModelKeyDown(int keyCode) {
        int scancode = modelKeyToScancode(keyCode);
        return scancode > 0 && keyStates[scancode];
    }

    public static boolean isModelMouseButtonDown(int button) {
        // Existing models use GLFW's zero-based left, right, middle order.
        return switch (button) {
            case 0 -> mouseStates[MOUSE_BUTTON_LEFT];
            case 1 -> mouseStates[MOUSE_BUTTON_RIGHT];
            case 2 -> mouseStates[MOUSE_BUTTON_MIDDLE];
            case 3, 4, 5, 6, 7 -> mouseStates[button + 1];
            default -> false;
        };
    }

    private static int modelKeyToScancode(int keyCode) {
        // MoLang input functions still accept the GLFW key codes stored in existing models.
        if (keyCode >= 'A' && keyCode <= 'Z') return KEY_A + keyCode - 'A';
        if (keyCode >= '1' && keyCode <= '9') return KEY_1 + keyCode - '1';
        if (keyCode >= 290 && keyCode <= 301) return KEY_F1 + keyCode - 290;
        if (keyCode >= 302 && keyCode <= 313) return KEY_F13 + keyCode - 302;
        if (keyCode >= 321 && keyCode <= 329) return KEY_NUMPAD1 + keyCode - 321;
        return switch (keyCode) {
            case '0' -> KEY_0;
            case ' ' -> KEY_SPACE;
            case '\'' -> KEY_APOSTROPHE;
            case ',' -> KEY_COMMA;
            case '-' -> KEY_MINUS;
            case '.' -> KEY_PERIOD;
            case '/' -> KEY_SLASH;
            case ';' -> KEY_SEMICOLON;
            case '=' -> KEY_EQUALS;
            case '[' -> KEY_LBRACKET;
            case '\\' -> KEY_BACKSLASH;
            case ']' -> KEY_RBRACKET;
            case '`' -> KEY_GRAVE;
            case 161 -> SDL_SCANCODE_NONUSBACKSLASH;
            case 162 -> SDL_SCANCODE_INTERNATIONAL1;
            case 256 -> KEY_ESCAPE;
            case 257 -> KEY_RETURN;
            case 258 -> KEY_TAB;
            case 259 -> KEY_BACKSPACE;
            case 260 -> KEY_INSERT;
            case 261 -> KEY_DELETE;
            case 262 -> KEY_RIGHT;
            case 263 -> KEY_LEFT;
            case 264 -> KEY_DOWN;
            case 265 -> KEY_UP;
            case 266 -> KEY_PAGEUP;
            case 267 -> KEY_PAGEDOWN;
            case 268 -> KEY_HOME;
            case 269 -> KEY_END;
            case 280 -> KEY_CAPSLOCK;
            case 281 -> KEY_SCROLLLOCK;
            case 282 -> KEY_NUMLOCK;
            case 283 -> KEY_PRINTSCREEN;
            case 284 -> KEY_PAUSE;
            case 320 -> KEY_NUMPAD0;
            case 330 -> SDL_SCANCODE_KP_PERIOD;
            case 331 -> SDL_SCANCODE_KP_DIVIDE;
            case 332 -> KEY_MULTIPLY;
            case 333 -> SDL_SCANCODE_KP_MINUS;
            case 334 -> KEY_ADD;
            case 335 -> KEY_NUMPADENTER;
            case 336 -> KEY_NUMPADEQUALS;
            case 340 -> KEY_LSHIFT;
            case 341 -> KEY_LCONTROL;
            case 342 -> KEY_LALT;
            case 343 -> KEY_LGUI;
            case 344 -> KEY_RSHIFT;
            case 345 -> KEY_RCONTROL;
            case 346 -> KEY_RALT;
            case 347 -> KEY_RGUI;
            case 348 -> SDL_SCANCODE_APPLICATION;
            default -> 0;
        };
    }
}
