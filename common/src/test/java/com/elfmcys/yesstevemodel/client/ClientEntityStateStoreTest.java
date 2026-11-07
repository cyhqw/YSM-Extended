package com.elfmcys.yesstevemodel.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientEntityStateStoreTest {
    @BeforeAll
    static void initializeMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }
    @Test
    void pickupKeepsTheSameCapabilityForItsThreeTicksThenReleasesIt() {
        Fixture fixture = new Fixture();
        Projectile projectile = fixture.projectile();
        Object original = fixture.store.get(projectile, Object.class, Object::new).orElseThrow();
        when(projectile.isRemoved()).thenReturn(true);

        for (long time = 100; time <= 103; time++) {
            fixture.gameTime.set(time);
            fixture.store.retainLevel(fixture.level);
            assertSame(original, fixture.store.get(projectile, Object.class,
                    () -> fail("A pickup render must reuse the existing capability")).orElseThrow());
        }

        fixture.gameTime.set(106);
        fixture.store.retainLevel(fixture.level);
        assertTrue(fixture.store.get(projectile, Object.class,
                () -> fail("Expired removed projectiles must not create state")).isEmpty());
    }

    @Test
    void cleanupCallsWhileTheWorldIsPausedDoNotAdvanceThePickupLifetime() {
        Fixture fixture = new Fixture();
        Projectile projectile = fixture.projectile();
        Object original = fixture.store.get(projectile, Object.class, Object::new).orElseThrow();
        when(projectile.isRemoved()).thenReturn(true);

        for (int i = 0; i < 100; i++) fixture.store.retainLevel(fixture.level);

        assertSame(original, fixture.store.get(projectile, Object.class,
                () -> fail("Paused game time must preserve the pickup model")).orElseThrow());
        fixture.gameTime.set(106);
        fixture.store.retainLevel(fixture.level);
        assertTrue(fixture.store.get(projectile, Object.class, Object::new).isEmpty());
    }

    @Test
    void changingWorldImmediatelyDropsTheOldPickupState() {
        Fixture fixture = new Fixture();
        Projectile projectile = fixture.projectile();
        fixture.store.get(projectile, Object.class, Object::new);
        when(projectile.isRemoved()).thenReturn(true);
        fixture.store.retainLevel(fixture.level);

        fixture.store.retainLevel(mock(ClientLevel.class));

        assertTrue(fixture.store.get(projectile, Object.class,
                () -> fail("A pickup from a previous world must not be recreated")).isEmpty());
    }

    @Test
    void ordinaryRemovedEntitiesAreEvictedWithoutThePickupGracePeriod() {
        Fixture fixture = new Fixture();
        Entity entity = mock(Entity.class);
        when(entity.level()).thenReturn(fixture.level);
        fixture.store.get(entity, Object.class, Object::new);
        when(entity.isRemoved()).thenReturn(true);

        fixture.store.retainLevel(fixture.level);

        assertTrue(fixture.store.get(entity, Object.class,
                () -> fail("A removed non-projectile must not create state")).isEmpty());
    }

    @Test
    void removedEntitiesCannotCreateNewCapabilitiesEvenDuringRetention() {
        Fixture fixture = new Fixture();
        Projectile projectile = fixture.projectile();
        fixture.store.get(projectile, Object.class, Object::new);
        when(projectile.isRemoved()).thenReturn(true);

        assertTrue(fixture.store.get(projectile, String.class,
                () -> fail("Retaining an old state does not authorize creating a new state type")).isEmpty());

        Projectile unseen = fixture.projectile();
        when(unseen.isRemoved()).thenReturn(true);
        assertTrue(fixture.store.get(unseen, Object.class,
                () -> fail("An unseen removed entity must not create state")).isEmpty());
    }

    @Test
    void disconnectClearsAllRetainedPickupState() {
        Fixture fixture = new Fixture();
        Projectile projectile = fixture.projectile();
        fixture.store.get(projectile, Object.class, Object::new);
        when(projectile.isRemoved()).thenReturn(true);
        fixture.store.retainLevel(fixture.level);

        fixture.store.retainLevel(null);

        assertTrue(fixture.store.get(projectile, Object.class,
                () -> fail("Disconnect must release the pickup capability")).isEmpty());
    }

    private static final class Fixture {
        private final ClientEntityStateStore store = new ClientEntityStateStore();
        private final ClientLevel level = mock(ClientLevel.class);
        private final AtomicLong gameTime = new AtomicLong(100);

        private Fixture() {
            when(level.isClientSide()).thenReturn(true);
            when(level.getGameTime()).thenAnswer(ignored -> gameTime.get());
        }

        private Projectile projectile() {
            Projectile projectile = mock(Projectile.class);
            when(projectile.level()).thenReturn(level);
            return projectile;
        }
    }
}
