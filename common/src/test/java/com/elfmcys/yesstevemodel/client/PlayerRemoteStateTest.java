package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.entity.PlayerEntityFrameState;
import com.elfmcys.yesstevemodel.network.message.S2CSyncPlayerStatePacket;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class PlayerRemoteStateTest {
    @BeforeAll static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test void remotePlayerUsesObservationsUntilEachServerValueArrives() {
        Player player = mock(Player.class);
        when(player.getHealth()).thenReturn(17.2f);
        when(player.getMaxHealth()).thenReturn(20f);
        PlayerEntityFrameState state = new PlayerEntityFrameState(player, false);
        assertEquals(18, state.getHealth());
        state.applySyncMessage(new S2CSyncPlayerStatePacket(1).setHealth(12));
        assertEquals(12, state.getHealth());
        assertEquals(20, state.getMaxHealth());
        state.applySyncMessage(new S2CSyncPlayerStatePacket(1).setMaxHealth(30));
        assertEquals(12, state.getHealth());
        assertEquals(30, state.getMaxHealth());
    }

    @Test void resetDiscardsRemoteStateForTheNextWorld() {
        Player player = mock(Player.class);
        when(player.getHealth()).thenReturn(20f);
        PlayerEntityFrameState state = new PlayerEntityFrameState(player, false);
        state.applySyncMessage(new S2CSyncPlayerStatePacket(1).setHealth(3));
        state.reset();
        assertEquals(20, state.getHealth());
    }

    @Test void localObservationWinsForTheLocalPlayer() {
        Player player = mock(Player.class);
        when(player.getHealth()).thenReturn(19f);
        PlayerEntityFrameState state = new PlayerEntityFrameState(player, true);
        state.applySyncMessage(new S2CSyncPlayerStatePacket(1).setHealth(3));
        assertEquals(19, state.getHealth());
    }

    @Test void serverStateDoesNotSuppressVanillaShieldImpactEvents() {
        Player player = mock(Player.class);
        PlayerEntityFrameState state = new PlayerEntityFrameState(player, false);
        S2CSyncPlayerStatePacket message = new S2CSyncPlayerStatePacket(1);
        message.flags = 1024;
        message.shieldBlockCooldown = false;
        state.applySyncMessage(message);
        try (var impacts = mockStatic(com.elfmcys.yesstevemodel.client.event.ShieldBlockCooldownEvent.class)) {
            impacts.when(() -> com.elfmcys.yesstevemodel.client.event.ShieldBlockCooldownEvent.isOnCooldown(player)).thenReturn(true);
            org.junit.jupiter.api.Assertions.assertTrue(state.isShieldBlocking());
        }
    }
}
