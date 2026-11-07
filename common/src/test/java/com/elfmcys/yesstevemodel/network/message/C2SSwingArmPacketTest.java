package com.elfmcys.yesstevemodel.network.message;

import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class C2SSwingArmPacketTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void mainHandSwingReachesTrackingPlayersWithoutEchoingToSender() {
        verifyNewSwing(InteractionHand.MAIN_HAND, ClientboundAnimatePacket.SWING_MAIN_HAND);
    }

    @Test
    void offHandSwingPreservesTheVanillaAnimationAction() {
        verifyNewSwing(InteractionHand.OFF_HAND, ClientboundAnimatePacket.SWING_OFF_HAND);
    }

    @Test
    void unfinishedSwingIsNotRestartedOrBroadcastAgain() {
        ServerPlayer sender = mock(ServerPlayer.class);
        when(sender.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(ItemStack.EMPTY);
        sender.swinging = true;
        sender.swingTime = 1;

        C2SSwingArmPacket.processSwingArm(new C2SSwingArmPacket(InteractionHand.MAIN_HAND), sender);

        assertEquals(1, sender.swingTime);
        verify(sender, never()).level();
    }

    private static void verifyNewSwing(InteractionHand hand, int action) {
        ServerPlayer sender = mock(ServerPlayer.class);
        ServerLevel level = mock(ServerLevel.class);
        ServerChunkCache chunks = mock(ServerChunkCache.class);
        when(sender.getItemInHand(hand)).thenReturn(ItemStack.EMPTY);
        when(sender.getId()).thenReturn(42);
        when(sender.level()).thenReturn(level);
        when(level.getChunkSource()).thenReturn(chunks);

        C2SSwingArmPacket.processSwingArm(new C2SSwingArmPacket(hand), sender);

        assertTrue(sender.swinging);
        assertEquals(-1, sender.swingTime);
        assertEquals(hand, sender.swingingArm);
        ArgumentCaptor<ClientboundAnimatePacket> packet = ArgumentCaptor.forClass(ClientboundAnimatePacket.class);
        verify(chunks).sendToTrackingPlayers(eq(sender), packet.capture());
        assertEquals(42, packet.getValue().getId());
        assertEquals(action, packet.getValue().getAction());
        verifyNoMoreInteractions(chunks);
    }
}
