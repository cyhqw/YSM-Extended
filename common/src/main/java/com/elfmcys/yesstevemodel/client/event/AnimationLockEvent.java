package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.input.AnimationRouletteKey;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SPlayAnimationPacket;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.client.ClientRawInputEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec2;

public class AnimationLockEvent {

    private static boolean animationLocked = false;

    private AnimationLockEvent() {
    }

    public static void register() {
        ClientRawInputEvent.KEY_PRESSED.register((client, action, event) -> {
            if (action == 1 && AnimationRouletteKey.KEY_LOCK.matches(event)) {
                toggleLock();
            }
            return EventResult.pass();
        });
        ClientTickEvent.CLIENT_POST.register(AnimationLockEvent::onClientTick);
    }

    private static void onClientTick(Minecraft client) {
        LocalPlayer localPlayer;
        if (!animationLocked && (localPlayer = client.player) != null && isPlayerMoving(localPlayer)) {
            PlayerCapability.get(localPlayer).ifPresent(cap -> {
                if (cap.isModelSwitching()) {
                    cap.clearModelSwitch();
                    if (NetworkHandler.isClientConnected()) {
                        NetworkHandler.sendToServer(C2SPlayAnimationPacket.createDefault());
                    }
                }
            });
        }
    }

    public static boolean isPlayerMoving(LocalPlayer localPlayer) {
        ClientInput input = localPlayer.input;
        if (input == null) {
            return false;
        }
        Vec2 movement = input.getMoveVector();
        return isSignificantImpulse(movement.x) || isSignificantImpulse(movement.y)
                || input.keyPresses.jump() || input.keyPresses.shift();
    }

    private static boolean isSignificantImpulse(float impulse) {
        return Math.abs(impulse) > 1.0E-5f;
    }

    public static void toggleLock() {
        animationLocked = !animationLocked;
        ClientOnlySelection.setAnimationLocked(animationLocked);
    }

    public static void restoreLock() {
        animationLocked = ClientOnlySelection.isAnimationLocked();
    }

    public static boolean isLocked() {
        return animationLocked;
    }
}
