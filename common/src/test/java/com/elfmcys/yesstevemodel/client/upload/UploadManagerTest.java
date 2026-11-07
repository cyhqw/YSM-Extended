package com.elfmcys.yesstevemodel.client.upload;

import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.Collection;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UploadManagerTest {
    private final Minecraft client = mock(Minecraft.class);
    private final TextureManager manager = mock(TextureManager.class);
    private final OuterFileTexture texture = mock(OuterFileTexture.class);
    private final Identifier location = Identifier.fromNamespaceAndPath("yes_steve_model", "test/icon");
    private MockedStatic<Minecraft> minecraft;
    private MockedStatic<RenderSystem> renderSystem;

    @BeforeEach
    void setUp() throws Exception {
        clearQueues();
        minecraft = mockStatic(Minecraft.class);
        minecraft.when(Minecraft::getInstance).thenReturn(client);
        when(client.getTextureManager()).thenReturn(manager);
        renderSystem = mockStatic(RenderSystem.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        clearQueues();
        renderSystem.close();
        minecraft.close();
    }

    @Test
    void uploadsBeforeRegisteringAndPublishesReadinessOnlyAfterRegistration() {
        when(texture.doLoad()).thenReturn(true);
        doAnswer(invocation -> {
            assertFalse(UploadManager.isNamedTextureReady(location));
            return null;
        }).when(manager).register(location, texture);

        UploadManager.enqueueNamedTexture(location, texture);
        assertFalse(UploadManager.isNamedTextureReady(location));
        UploadManager.processPendingUploads();

        var order = inOrder(texture, manager);
        order.verify(texture).prepareAsync();
        order.verify(texture).doLoad();
        order.verify(manager).register(location, texture);
        assertTrue(UploadManager.isNamedTextureReady(location));

        UploadManager.releaseNamedTexture(location);
        UploadManager.processPendingUploads();
        verify(manager).release(location);
        verify(texture, never()).close(); // TextureManager owns the registered texture's close.
        assertFalse(UploadManager.isNamedTextureReady(location));
    }

    @Test
    void decodeFailureNeverRegistersAnUninitializedTexture() {
        when(texture.doLoad()).thenReturn(false);
        UploadManager.enqueueNamedTexture(location, texture);

        UploadManager.processPendingUploads();

        verify(texture).doLoad();
        verify(manager, never()).register(any(), any());
        assertFalse(UploadManager.isNamedTextureReady(location));
    }

    @Test
    void cancellingAPendingUploadDiscardsCpuPreparationWithoutCreatingGpuResources() {
        when(texture.isPreparationPending()).thenReturn(true);
        UploadManager.enqueueNamedTexture(location, texture);
        UploadManager.processPendingUploads();

        UploadManager.releaseNamedTexture(location);
        UploadManager.processPendingUploads();

        verify(texture).discardPreparedImage();
        verify(texture, never()).doLoad();
        verify(manager, never()).register(any(), any());
        verify(manager).release(location);
    }

    @Test
    void promotingAnAlreadyQueuedBaseTextureUploadsItBeforePreviewTextures() {
        OuterFileTexture selected = mock(OuterFileTexture.class);
        when(texture.doLoad()).thenReturn(true);
        when(selected.doLoad()).thenReturn(true);
        UploadManager.prioritize(texture, 2);
        UploadManager.prioritize(selected, 3);
        UploadManager.prioritize(selected, 0);
        UploadManager.processPendingUploads();
        UploadManager.processPendingUploads();
        var order = inOrder(selected, texture);
        order.verify(selected).doLoad();
        order.verify(texture).doLoad();
        verify(selected, times(1)).doLoad();
    }

    private static void clearQueues() throws Exception {
        for (String name : new String[]{"textureCache", "pendingUploads", "uploadPriorities", "namedTextures", "expiredTextures", "pendingReleases"}) {
            var field = UploadManager.class.getDeclaredField(name);
            field.setAccessible(true);
            Object value = field.get(null);
            if (value instanceof Map<?, ?> map) map.clear();
            else ((Collection<?>) value).clear();
        }
    }
}
