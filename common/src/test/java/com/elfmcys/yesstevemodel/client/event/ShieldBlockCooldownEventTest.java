package com.elfmcys.yesstevemodel.client.event;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShieldBlockCooldownEventTest {
    @BeforeAll
    static void initializeMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }
    @Test
    void usingAShieldDoesNotPretendAnImpactHasOccurred() {
        LivingEntity player = mock(LivingEntity.class);
        when(player.isBlocking()).thenReturn(true);
        assertFalse(ShieldBlockCooldownEvent.isOnCooldown(player));
    }

    @Test
    void impactExpiresInGameTimeAndCanBeRetriggered() {
        ClientLevel level = mock(ClientLevel.class);
        when(level.isClientSide()).thenReturn(true);
        AtomicLong time = new AtomicLong(20);
        when(level.getGameTime()).thenAnswer(ignored -> time.get());
        LivingEntity player = mock(LivingEntity.class);
        when(player.level()).thenReturn(level);
        ShieldBlockCooldownEvent.onShieldBlock(player);
        assertTrue(ShieldBlockCooldownEvent.isOnCooldown(player));
        for (int i = 0; i < 20; i++) assertTrue(ShieldBlockCooldownEvent.isOnCooldown(player));
        time.set(25);
        assertFalse(ShieldBlockCooldownEvent.isOnCooldown(player));
        ShieldBlockCooldownEvent.onShieldBlock(player);
        assertTrue(ShieldBlockCooldownEvent.isOnCooldown(player));
        when(player.isRemoved()).thenReturn(true);
        assertFalse(ShieldBlockCooldownEvent.isOnCooldown(player));
    }
}
