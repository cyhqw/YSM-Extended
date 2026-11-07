package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlayerPreviewEntityTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void newlyCreatedDummiesHaveDistinctIdsBeforeVanillaItemExtraction() throws Exception {
        Minecraft client = mock(Minecraft.class);
        client.level = mock(ClientLevel.class);
        when(client.level.isClientSide()).thenReturn(true);
        Class<? extends Player> dummyClass = Class.forName(PlayerPreviewEntity.class.getName() + "$DummyPlayer")
                .asSubclass(Player.class);
        var constructor = dummyClass.getDeclaredConstructor();
        constructor.setAccessible(true);
        try (var minecraft = mockStatic(Minecraft.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            Player first = constructor.newInstance();
            Player second = constructor.newInstance();

            assertTrue(first.getId() < 0);
            assertTrue(second.getId() < 0);
            assertNotEquals(first.getId(), second.getId());
            assertNotEquals(first.getId(), PreviewEntityIds.next());
            // Even an empty equipment slot reads the entity ID before checking the item.
            ItemModelResolver resolver = new ItemModelResolver(null);
            assertDoesNotThrow(() -> resolver.updateForLiving(new ItemStackRenderState(),
                    ItemStack.EMPTY, ItemDisplayContext.HEAD, first));
        }
    }

    @Test
    void bothAnimationOverloadsSkipTheDummyWhenNoClientWorldIsAvailable() {
        PlayerPreviewEntity preview = mock(PlayerPreviewEntity.class, CALLS_REAL_METHODS);
        doReturn(false).when(preview).preparePreviewLevel();
        @SuppressWarnings("unchecked")
        Consumer<EntityModelData> overrides = mock(Consumer.class);
        try (var renderSystem = mockStatic(RenderSystem.class)) {
            assertNull(preview.processAnimationImpl(.25f, false));
            assertNull(preview.processAnimationImpl(.25f, false, overrides));

            verify(preview, times(2)).preparePreviewLevel();
            verify(preview, never()).awaitAsyncResult();
            verifyNoInteractions(overrides);
            renderSystem.verifyNoInteractions();
        }
    }

    @Test
    void readyPreviewPreparesTheWorldBeforeJoiningAnimationWork() {
        PlayerPreviewEntity preview = mock(PlayerPreviewEntity.class, CALLS_REAL_METHODS);
        doReturn(true).when(preview).preparePreviewLevel();
        doNothing().when(preview).tickModel();
        try (var renderSystem = mockStatic(RenderSystem.class)) {
            assertNull(preview.processAnimationImpl(.25f, false, data -> data.headPitch = 10));

            var order = inOrder(preview);
            order.verify(preview).preparePreviewLevel();
            order.verify(preview).tickModel();
            order.verify(preview).awaitAsyncResult();
            renderSystem.verify(RenderSystem::assertOnRenderThread);
        }
    }

    @Test
    void preparingTheDummyRebindsAChangedWorldAndRejectsDisconnectedExtraction() throws Exception {
        Minecraft client = mock(Minecraft.class);
        PlayerPreviewEntity preview = mock(PlayerPreviewEntity.class, CALLS_REAL_METHODS);
        Class<? extends Player> dummyClass = Class.forName(PlayerPreviewEntity.class.getName() + "$DummyPlayer")
                .asSubclass(Player.class);
        Player dummy = mock(dummyClass, CALLS_REAL_METHODS);
        var entityField = AnimatableEntity.class.getDeclaredField("entity");
        entityField.setAccessible(true);
        entityField.set(preview, dummy);
        ClientLevel first = mock(ClientLevel.class);
        ClientLevel second = mock(ClientLevel.class);
        try (var minecraft = mockStatic(Minecraft.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            assertFalse(preview.preparePreviewLevel());

            client.level = first;
            assertTrue(preview.preparePreviewLevel());
            assertSame(first, dummy.level());
            client.level = second;
            assertTrue(preview.preparePreviewLevel());
            assertSame(second, dummy.level());

            client.level = null;
            assertFalse(preview.preparePreviewLevel());
        }
    }
}
