package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import dev.architectury.event.events.client.ClientPlayerEvent;
import net.minecraft.client.player.LocalPlayer;
import com.elfmcys.yesstevemodel.api.capability.CapabilityLifecycle;

public final class ClientPlayerCloneEvent {

    private ClientPlayerCloneEvent() {
    }

    public static void register() {
        ClientPlayerEvent.CLIENT_PLAYER_RESPAWN.register(ClientPlayerCloneEvent::onClientPlayerRespawn);
    }

    private static void onClientPlayerRespawn(LocalPlayer oldPlayer, LocalPlayer newPlayer) {
        CapabilityLifecycle.revive(oldPlayer);
        // Dead players can be evicted from the client state store before respawn arrives.
        // Bind the replacement to the saved profile even when there is no state left to copy.
        PlayerCapability.get(newPlayer).ifPresent(newCapability -> PlayerCapability.get(oldPlayer)
                .ifPresentOrElse(newCapability::copyFrom, newCapability::loadClientProfile));
        CapabilityLifecycle.invalidate(oldPlayer);
    }
}
