package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.input.AnimationRouletteKey;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.TouhouLittleMaidCompat;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.config.ServerConfig;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.util.InputUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import com.mojang.blaze3d.platform.InputConstants;

public final class RouletteSessionController {
    private static final WheelGesture gesture = new WheelGesture();
    private static PlayerCapability player;
    private static ModelAssembly assembly;
    private static WheelScreen wheel;
    private static Screen child;
    private static int physicalKey;
    private static boolean mouseBinding;
    private static java.lang.ref.WeakReference<WheelCatalog> cached = new java.lang.ref.WeakReference<>(null);
    private static String language;

    private RouletteSessionController() {}
    public static boolean key(long window, int action, KeyEvent event) {
        var client = Minecraft.getInstance();
        if (window != client.getWindow().handle()) return false;
        if (client.gui.screen() instanceof WheelEditor editor) {
            if (event.key() == InputConstants.KEY_ESCAPE && action == InputConstants.PRESS) {
                if (editor.typing()) editor.unfocus(); else editor.handleEscape();
                return true;
            }
            return false;
        }
        if (event.key() == InputConstants.KEY_ESCAPE && action == InputConstants.PRESS && owns(client.gui.screen())) { close(); return true; }
        int code = event.key();
        boolean captured = gesture.state() != WheelGesture.State.IDLE && !mouseBinding && physicalKey == code;
        return (captured || InputUtil.isKeyPressed(event, AnimationRouletteKey.KEY_ROULETTE)) && handle(client, action, code, false);
    }
    public static boolean mouse(long window, int action, MouseButtonEvent event) {
        var client = Minecraft.getInstance();
        if (client.gui.screen() instanceof WheelEditor) return false;
        return window == client.getWindow().handle() && AnimationRouletteKey.KEY_ROULETTE.matchesMouse(event) && handle(client, action, event.button(), true);
    }
    private static boolean handle(Minecraft client, int action, int code, boolean mouse) {
        if (gesture.state() == WheelGesture.State.IDLE) {
            if (action != InputConstants.PRESS || !InputUtil.isPlayerReady() || client.player == null || !client.player.isAlive() || !allowed()) return false;
            if (TouhouLittleMaidCompat.isMaidChatAvailable()) { TouhouLittleMaidCompat.openMaidChat(); return true; }
            var cap = PlayerCapability.get(client.player).orElse(null);
            if (cap == null || cap.getModelAssembly() == null) return false;
            var properties = cap.getModelAssembly().getModelData().getModelProperties();
            if (properties.getExtraAnimation().isEmpty() && properties.getExtraAnimationButtons().isEmpty()) return false;
            player = cap;
            assembly = cap.getModelAssembly();
            physicalKey = code;
            mouseBinding = mouse;
            WheelCamera.press(cap);
            gesture.press(System.nanoTime(), GeneralConfig.WHEEL_HOLD_MS.get().longValue());
            return true;
        }
        if (physicalKey != Integer.MIN_VALUE && (mouse != mouseBinding || code != physicalKey)) return false;
        if (!valid(client)) { abandon(client); return false; }
        switch (gesture.state()) {
            case PENDING -> {
                if (client.gui.screen() != null) { reset(false); return false; }
                if (action == InputConstants.RELEASE) {
                    WheelCamera.release();
                    if (gesture.tap(System.nanoTime())) open(client, false, true, ""); else reset(false);
                }
            }
            case FULL, QUICK -> {
                if (!owns(client.gui.screen())) { reset(false); return false; }
                if (gesture.state() == WheelGesture.State.QUICK && action == InputConstants.RELEASE) {
                    WheelScreen selection = wheel;
                    var preset = selection.pointedPreset();
                    close();
                    if (preset != null) selection.executor.execute(preset);
                } else if (gesture.state() == WheelGesture.State.FULL && action == InputConstants.PRESS) close();
            }
            default -> { return false; }
        }
        return true;
    }
    private static boolean allowed() { return !NetworkHandler.isClientConnected() || ServerConfig.CAN_SWITCH_MODEL.get(); }
    private static boolean valid(Minecraft client) {
        // Losing window focus must not close an open wheel/editor screen: they are not pause screens, just like the
        // model gallery, so the game should keep running. Abandoning the session here would leave the screen null and
        // let vanilla's pause-on-lost-focus open the pause menu.
        return client.gui.overlay() == null && player != null && client.player == player.getEntity() && client.player.isAlive()
                && client.level == client.player.level() && player.getModelAssembly() == assembly && allowed();
    }
    public static void tick(Minecraft client) {
        WheelCamera.checkOwner(client);
        if (gesture.state() == WheelGesture.State.IDLE) return;
        if (!valid(client)) {
            abandon(client);
            return;
        }
        if (gesture.state() == WheelGesture.State.PENDING) {
            if (!InputUtil.isPlayerReady()) reset(false);
            else if (gesture.hold(System.nanoTime())) open(client, true, false, "");
        } else if (!owns(client.gui.screen())) reset(false);
    }
    public static void browse(PlayerCapability target, String category) {
        if (gesture.state() != WheelGesture.State.IDLE || !allowed() || target.getModelAssembly() == null) return;
        var properties = target.getModelAssembly().getModelData().getModelProperties();
        if (properties.getExtraAnimation().isEmpty() && properties.getExtraAnimationButtons().isEmpty()) return;
        player = target; assembly = target.getModelAssembly(); physicalKey = Integer.MIN_VALUE;
        gesture.browse(); open(Minecraft.getInstance(), false, false, category);
    }
    private static void open(Minecraft client, boolean quick, boolean compose, String category) {
        WheelCatalog catalog = cached.get();
        String locale = client.getLanguageManager().getSelected();
        if (catalog == null || catalog.assembly != assembly || !locale.equals(language)) {
            catalog = new WheelCatalog(assembly); cached = new java.lang.ref.WeakReference<>(catalog); language = locale;
        }
        wheel = new WheelScreen(new WheelActionExecutor(player, catalog), quick, category);
        if (compose) WheelCamera.open(); else WheelCamera.clear();
        client.gui.setScreen(wheel);
    }
    static void showChild(Screen screen) { child = screen; Minecraft.getInstance().gui.setScreen(screen); }
    static boolean owns(Screen screen) { return screen != null && wheel != null && (screen == wheel || screen == child); }
    public static void close() {
        var client = Minecraft.getInstance();
        boolean dismiss = owns(client.gui.screen());
        if (dismiss && client.gui.screen() == wheel) wheel.flushPanel();
        reset(dismiss);
        if (dismiss) client.gui.setScreen(null);
    }
    private static void reset(boolean ease) {
        WheelCamera.release();
        if (ease) WheelCamera.close(); else WheelCamera.clear();
        gesture.cancel(); player = null; assembly = null; wheel = null; child = null;
    }
    private static void abandon(Minecraft client) {
        boolean dismiss = owns(client.gui.screen()) && client.level != null && client.player != null;
        reset(false);
        if (dismiss) client.gui.setScreen(null);
    }
}
