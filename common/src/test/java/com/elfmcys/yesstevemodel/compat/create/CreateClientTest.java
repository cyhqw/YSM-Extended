package com.elfmcys.yesstevemodel.compat.create;

import com.elfmcys.yesstevemodel.client.animation.AnimationManager;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.PredicateBasedController;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.elfmcys.yesstevemodel.compat.parcool.ParcoolCompat;
import com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CreateClientTest {
    public static class RendererFixture {
        private static final Set<UUID> hangingPlayers = new HashSet<>();
    }

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void synchronizedHangingStateTracksEachPlayerJoiningAndLeaving() {
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(player.getUUID()).thenReturn(id);
        try (var access = mockStatic(OptionalClientAccess.class, CALLS_REAL_METHODS)) {
            access.when(() -> OptionalClientAccess.type("com.simibubi.create.foundation.render.PlayerSkyhookRenderer")).thenReturn(RendererFixture.class);
            assertTrue(CreateClient.isLoaded());
            assertFalse(CreateClient.hanging(player));
            RendererFixture.hangingPlayers.add(UUID.randomUUID());
            assertFalse(CreateClient.hanging(player), "Another player's skyhook state must not affect this player");
            RendererFixture.hangingPlayers.add(id);
            assertTrue(CreateClient.hanging(player));
            RendererFixture.hangingPlayers.remove(id);
            assertFalse(CreateClient.hanging(player), "Dismounting must release the hanging state");
        } finally {
            RendererFixture.hangingPlayers.clear();
        }
    }

    @Test
    void absentCreateDoesNotReportHanging() {
        Player player = mock(Player.class);
        try (var access = mockStatic(OptionalClientAccess.class, CALLS_REAL_METHODS)) {
            access.when(() -> OptionalClientAccess.type("com.simibubi.create.foundation.render.PlayerSkyhookRenderer")).thenReturn(null);
            assertFalse(CreateClient.isLoaded());
            assertFalse(CreateClient.hanging(player));
            assertFalse(CreateClient.hanging(null));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void mainControllerUsesLegacyZiplineAnimationUntilHangingEnds() {
        CustomPlayerEntity model = mock(CustomPlayerEntity.class);
        Player player = mock(Player.class);
        when(model.getEntity()).thenReturn(player);
        var event = new AnimationEvent<>(model, 0, 0, 1, 0, 0, false, false, new EntityModelData());
        PredicateBasedController<CustomPlayerEntity> controller = mock(PredicateBasedController.class);
        event.setController(controller);
        var predicate = new AnimationManager();
        try (var create = mockStatic(CreateCompat.class);
             var parcool = mockStatic(ParcoolCompat.class)) {
            create.when(() -> CreateCompat.isPlayerOnCreateContraption(player)).thenReturn(true);
            assertEquals(PlayState.CONTINUE, predicate.predicate(event, null));
            verify(controller).setAnimation("parcool:ride_zipline");
            clearInvocations(controller);
            create.when(() -> CreateCompat.isPlayerOnCreateContraption(player)).thenReturn(false);
            assertEquals(PlayState.STOP, predicate.predicate(event, null));
            verifyNoInteractions(controller);
        }
    }
}
