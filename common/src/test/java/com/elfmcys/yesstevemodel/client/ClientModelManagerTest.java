package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.ModelAssemblyFactory;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.model.format.ServerModelData;
import com.elfmcys.yesstevemodel.model.LocalModelRepository.CachedModelSource;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SRequestSwitchModelPacket;
import com.elfmcys.yesstevemodel.resource.models.ModelProperties;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ClientModelManagerTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"selected_skin", "missing_skin"})
    void readyServerSelectionSendsRequestedOrDefaultTextureWithoutApplyingLocally(String requestedTexture) throws Exception {
        String id = "fixture/server_selection";
        Map<String, ModelAssembly> originalCatalog = field("modelAssemblyMap");
        String originalSwitch = field("switchingModelId");
        String originalTexture = field("switchingTexture");
        try (MockedStatic<ClientOnlyMode> mode = mockStatic(ClientOnlyMode.class);
             MockedStatic<ClientOnlySelection> selection = mockStatic(ClientOnlySelection.class);
             MockedStatic<PlayerCapability> capabilities = mockStatic(PlayerCapability.class);
             MockedStatic<NetworkHandler> network = mockStatic(NetworkHandler.class)) {
            Selection fixture = new Selection(id, "selected_skin");
            ModelAssembly assembly = fixture.assembly("selected_skin");
            when(assembly.getAnimationBundle().getDefaultTextureName()).thenReturn("default_skin");
            setField("modelAssemblyMap", Map.of(id, assembly));
            setField("switchingModelId", null);

            ClientModelManager.selectModel(id, requestedTexture);

            ArgumentCaptor<C2SRequestSwitchModelPacket> packet = ArgumentCaptor.forClass(C2SRequestSwitchModelPacket.class);
            network.verify(() -> NetworkHandler.sendToServer(packet.capture()));
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                C2SRequestSwitchModelPacket.encode(packet.getValue(), buffer);
                assertEquals(id, buffer.readUtf());
                assertEquals("selected_skin".equals(requestedTexture) ? "selected_skin" : "default_skin", buffer.readUtf());
            } finally {
                buffer.release();
            }
            assertNull(field("switchingModelId"));
            selection.verifyNoInteractions();
            capabilities.verifyNoInteractions();
        } finally {
            setField("modelAssemblyMap", originalCatalog);
            setField("switchingModelId", originalSwitch);
            setField("switchingTexture", originalTexture);
        }
    }

    @Test
    void reconnectReusesValidatedResourcesAndAChangedSourceReplacesThem() throws Exception {
        Minecraft client = mock(Minecraft.class);
        doAnswer(invocation -> { invocation.<Runnable>getArgument(0).run(); return null; }).when(client).execute(any(Runnable.class));
        try (MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            ClientModelManager.resetSync();
            ClientModelManager.clearRetainedModels();
            CachedModelSource source = source("v1");
            ClientModelManager.installLocalModelSource("selected", source);
            ClientModelManager.flushPendingModels();
            Map<String, ?> sources = field("lazyModelSources");
            Object identity = sources.get("selected");
            ClientModelManager.installLocalModelSource("selected", source);
            assertSame(identity, sources.get("selected"), "Finishing the full scan must preserve the priority request");
            assertEquals(0, ClientModelManager.getPendingModelCount());

            ModelAssembly ready = mock(ModelAssembly.class);
            when(ready.getEstimatedRetainedBytes()).thenReturn(1024L);
            AtomicInteger generation = field("modelLoadGeneration");
            ConcurrentLinkedQueue<ClientModelManager.PendingModel> pending = field("pendingModelQueue");
            pending.add(new ClientModelManager.PendingModel(ready, "selected", generation.get()));
            ClientModelManager.flushPendingModels();
            ClientModelManager.resetSync();
            assertFalse(ClientModelManager.getModelAssemblyMap().containsKey("selected"));
            ClientModelManager.installLocalModelSource("selected", source);
            ClientModelManager.flushPendingModels();
            assertSame(ready, ClientModelManager.getModelAssemblyMap().get("selected"));

            ClientModelManager.resetSync();
            ClientModelManager.installLocalModelSource("selected", source("v2"));
            ClientModelManager.flushPendingModels();
            assertNotSame(ready, ClientModelManager.getModelAssemblyMap().get("selected"));
        } finally {
            ClientModelManager.clearRetainedModels();
            ((Map<?, ?>) field("lazyModelSources")).clear();
            ((Map<?, ?>) field("loadedLocalModelAccess")).clear();
            setField("modelAssemblyMap", Map.of());
            ClientModelManager.invalidateCatalogSession();
        }
    }

    @Test
    void discoveredMetadataIsNotARuntimeAssemblyAndQueriesDoNotRequestLoading() throws Exception {
        setField("modelAssemblyMap", Map.of());
        ((Map<?, ?>) field("lazyModelSources")).clear();
        ((Map<?, ?>) field("requests")).clear();
        try {
            ClientModelManager.installLocalModelSource("selected", source("old"));
            assertTrue(ClientModelManager.getModelAssemblyMap().isEmpty());
            assertNotNull(ClientModelManager.getCatalogEntries().get("selected"));
            for (int i = 0; i < 10; i++) {
                assertTrue(ClientModelManager.isModelPending("selected"));
                assertTrue(ClientModelManager.getModelContext("selected").isEmpty());
                var display = ClientModelManager.getCatalogDisplayModels().get("selected");
                assertNotNull(display.getModelData());
                assertDoesNotThrow(() -> com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter
                        .buildModelTooltip(display, "en_us", "selected", true));
            }
            assertEquals(0, ((Map<?, ?>) field("requests")).size());
            assertEquals(0, ClientModelManager.getPendingModelCount());
        } finally {
            ((Map<?, ?>) field("lazyModelSources")).clear();
            setField("catalogEntries", Map.of());
        }
    }

    private static CachedModelSource source(String revision) {
        ServerModelData data = mock(ServerModelData.class);
        ServerModelInfo info = mock(ServerModelInfo.class);
        when(data.getLoadedModelData()).thenReturn(info);
        ModelProperties properties = mock(ModelProperties.class);
        when(info.getModelProperties()).thenReturn(properties);
        when(info.getTranslations()).thenReturn(Map.of());
        when(info.getModelHash()).thenReturn("0000000000000000");
        when(info.getMainModelInfo()).thenReturn(new com.elfmcys.yesstevemodel.resource.models.MainModelInfo(1, 0, 0));
        return new CachedModelSource(data, Path.of("cache", revision), new byte[56], revision);
    }

    @Test
    void remoteReconnectKeepsCurrentPriorityAndReusesOnlyTheMatchingRevision() throws Exception {
        Minecraft client = mock(Minecraft.class);
        doAnswer(invocation -> { invocation.<Runnable>getArgument(0).run(); return null; }).when(client).execute(any(Runnable.class));
        try (var minecraft = mockStatic(Minecraft.class);
             var uploads = mockStatic(com.elfmcys.yesstevemodel.client.upload.UploadManager.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            synchronized (field("modelLoader")) {
                ClientModelManager.resetSync();
                ClientModelManager.clearRetainedModels();
                var source = source("remote-reuse");
                ClientModelManager.installRemoteModel("selected", source.model().getLoadedModelData(), source.cacheFile(),
                        source.key(), false, "server-a:v1");
                ModelAssembly ready = new Selection("selected", "skin").assembly("skin");
                when(ready.getEstimatedRetainedBytes()).thenReturn(1024L);
                AtomicInteger generation = field("modelLoadGeneration");
                ConcurrentLinkedQueue<ClientModelManager.PendingModel> pending = field("pendingModelQueue");
                pending.add(new ClientModelManager.PendingModel(ready, "selected", generation.get()));
                ClientModelManager.flushPendingModels();
                ClientModelManager.resetSync();
                ClientModelManager.onSyncConnected();
                ClientModelManager.requestUsedModel("selected", true, "skin");
                ClientModelManager.beginRemoteSync();
                assertEquals("selected", ClientModelManager.preferredModelId());
                assertEquals("skin", field("confirmedTexture"));

                ClientModelManager.installRemoteModel("selected", source.model().getLoadedModelData(), source.cacheFile(),
                        source.key(), false, "server-a:v1");
                assertSame(ready, ClientModelManager.getModelAssemblyMap().get("selected"));
                assertTrue(((Map<?, ?>) field("requests")).isEmpty(), "A cache hit must skip the build worker");

                ClientModelManager.resetSync();
                ClientModelManager.installRemoteModel("selected", source.model().getLoadedModelData(), source.cacheFile(),
                        source.key(), false, "server-b:v1");
                assertFalse(ClientModelManager.getModelAssemblyMap().containsKey("selected"));
                ClientModelManager.resetSync();
            }
        }
    }

    @Test
    void equippedModelSurvivesMoreRecentPreviewModelsAtDisconnect() throws Exception {
        Minecraft client = mock(Minecraft.class);
        doAnswer(invocation -> { invocation.<Runnable>getArgument(0).run(); return null; }).when(client).execute(any(Runnable.class));
        try (var minecraft = mockStatic(Minecraft.class);
             var uploads = mockStatic(com.elfmcys.yesstevemodel.client.upload.UploadManager.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            ClientModelManager.resetSync();
            ClientModelManager.clearRetainedModels();
            ModelAssembly selected = null;
            for (int i = 0; i < 5; i++) {
                String id = "retained-" + i;
                ClientModelManager.installLocalModelSource(id, source(id));
                ModelAssembly assembly = new Selection(id, "skin").assembly("skin");
                when(assembly.getEstimatedRetainedBytes()).thenReturn(1024L);
                AtomicInteger generation = field("modelLoadGeneration");
                ConcurrentLinkedQueue<ClientModelManager.PendingModel> pending = field("pendingModelQueue");
                pending.add(new ClientModelManager.PendingModel(assembly, id, generation.get()));
                ClientModelManager.flushPendingModels();
                if (i == 0) {
                    selected = assembly;
                    ClientModelManager.requestUsedModel(id, true, "skin");
                }
            }
            ClientModelManager.resetSync();
            ClientModelManager.installLocalModelSource("retained-0", source("retained-0"));
            ClientModelManager.flushPendingModels();
            assertSame(selected, ClientModelManager.getModelAssemblyMap().get("retained-0"));
            ClientModelManager.resetSync();
            ClientModelManager.clearRetainedModels();
        }
    }

    @Test
    void requestsForOneSourceAreDeduplicatedAndCanBePromotedBeforeAdmission() throws Exception {
        Minecraft client = mock(Minecraft.class);
        doAnswer(invocation -> { invocation.<Runnable>getArgument(0).run(); return null; }).when(client).execute(any(Runnable.class));
        try (MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            Object loader = field("modelLoader");
            synchronized (loader) {
                ClientModelManager.resetSync();
                ClientModelManager.installLocalModelSource("selected", source("dedup"));
                ClientModelManager.requestModel("selected", com.elfmcys.yesstevemodel.model.ModelLoadPriority.PREVIEW);
                Map<String, ?> requests = field("requests");
                Object request = requests.get("selected");
                ClientModelManager.requestModel("selected", com.elfmcys.yesstevemodel.model.ModelLoadPriority.CURRENT);
                assertSame(request, requests.get("selected"));
                assertEquals(1, requests.size());
                Field priority = request.getClass().getDeclaredField("priority");
                priority.setAccessible(true);
                assertEquals(com.elfmcys.yesstevemodel.model.ModelLoadPriority.CURRENT, priority.get(request));
                ClientModelManager.resetSync();
                assertTrue(requests.isEmpty());
            }
        }
    }

    @Test
    void remoteCatalogCannotReplaceOrReleaseTheBuiltinPrimaryFallback() throws Exception {
        Map<String, ModelAssembly> originalCatalog = field("modelAssemblyMap");
        ModelAssembly originalPrimary = field("localModelContext");
        ModelAssembly primary = mock(ModelAssembly.class);
        try {
            setField("modelAssemblyMap", Map.of("default", primary));
            setField("localModelContext", primary);
            ClientModelManager.installRemoteModel("default", mock(ServerModelInfo.class), Path.of("remote-default"),
                    new byte[56], false, "server-default");
            assertSame(primary, ClientModelManager.getModelAssemblyMap().get("default"));
            assertSame(primary, field("localModelContext"));
            verifyNoInteractions(primary);
        } finally {
            setField("modelAssemblyMap", originalCatalog);
            setField("localModelContext", originalPrimary);
        }
    }

    @Test
    void handshakeAndLazyGeometryCannotReportCompletionBeforeTheRemoteCatalog() throws Exception {
        Minecraft client = mock(Minecraft.class);
        doAnswer(invocation -> { invocation.<Runnable>getArgument(0).run(); return null; }).when(client).execute(any(Runnable.class));
        try (MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class);
             MockedStatic<ClientOnlyMode> mode = mockStatic(ClientOnlyMode.class);
             MockedStatic<NetworkHandler> network = mockStatic(NetworkHandler.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            network.when(NetworkHandler::isClientConnected).thenReturn(true);
            ClientModelManager.resetSync();
            ClientModelManager.onSyncConnected();
            ClientModelManager.SyncStatus status = field("syncState");
            assertEquals(ClientModelManager.SyncState.PREPARING, status.getCurrentState(),
                    "The server has answered, but its model catalog has not arrived yet");
            long session = ClientModelManager.beginRemoteSync();
            ClientModelManager.remoteSyncProgress(session, 1);
            ClientModelManager.processModelData(null, "already-installed-lazy-model", false, false);
            assertEquals(ClientModelManager.SyncState.SYNCING, status.getCurrentState());
            assertEquals(0, status.getSyncedModels(), "Loading geometry must not count a server catalog entry twice");
            ClientModelManager.completeRemoteSync(session);
            assertEquals(ClientModelManager.SyncState.IDLE, status.getCurrentState());
        } finally {
            ClientModelManager.invalidateCatalogSession();
        }
    }

    @Test
    void disconnectRejectsTheOldCompletionWithoutClearingTheNextWorldRequest() {
        ClientModelManager.invalidateCatalogSession();
        Minecraft client = mock(Minecraft.class);
        Queue<Runnable> callbacks = new ArrayDeque<>();
        doAnswer(invocation -> { callbacks.add(invocation.getArgument(0)); return null; }).when(client).execute(any(Runnable.class));
        try (MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            AtomicInteger oldReplies = new AtomicInteger();
            AtomicInteger newReplies = new AtomicInteger();
            var oldRequest = ClientModelManager.beginCatalogLoad(result -> oldReplies.incrementAndGet());
            assertNotNull(oldRequest);
            ClientModelManager.finishLocalReload(oldRequest, true, null);

            ClientModelManager.resetSync();
            var newRequest = ClientModelManager.beginCatalogLoad(result -> newReplies.incrementAndGet());
            assertNotNull(newRequest, "A new world must not be blocked by the previous world's scan");
            while (!callbacks.isEmpty()) callbacks.remove().run();

            assertEquals(0, oldReplies.get(), "Old command feedback must not appear in the new world");
            assertTrue(ClientModelManager.isCurrentCatalogLoad(newRequest));
            ClientModelManager.finishLocalReload(newRequest, true, null);
            while (!callbacks.isEmpty()) callbacks.remove().run();
            assertEquals(1, newReplies.get());
            ClientModelManager.finishLocalReload(newRequest, true, null);
            while (!callbacks.isEmpty()) callbacks.remove().run();
            assertEquals(1, newReplies.get(), "A completion callback must be delivered at most once");
        } finally {
            ClientModelManager.invalidateCatalogSession();
        }
    }

    @Test
    void aSecondReloadInTheSameSessionIsRejectedUntilTheFirstFinishes() {
        ClientModelManager.invalidateCatalogSession();
        Minecraft client = mock(Minecraft.class);
        doAnswer(invocation -> { invocation.<Runnable>getArgument(0).run(); return null; }).when(client).execute(any(Runnable.class));
        try (MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            var first = ClientModelManager.beginCatalogLoad(null);
            assertNotNull(first);
            assertNull(ClientModelManager.beginCatalogLoad(null));
            ClientModelManager.finishLocalReload(first, true, null);
            assertNotNull(ClientModelManager.beginCatalogLoad(null));
        } finally {
            ClientModelManager.invalidateCatalogSession();
        }
    }

    @Test
    void anAssemblyFinishedAfterInvalidationCannotEnterThePendingQueue() throws Exception {
        AtomicInteger generation = field("modelLoadGeneration");
        ConcurrentLinkedQueue<ClientModelManager.PendingModel> pending = field("pendingModelQueue");
        pending.clear();
        ModelAssembly obsolete = mock(ModelAssembly.class);
        Minecraft client = mock(Minecraft.class);
        Queue<Runnable> cleanup = new ArrayDeque<>();
        doAnswer(invocation -> { cleanup.add(invocation.getArgument(0)); return null; }).when(client).execute(any(Runnable.class));
        try (MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class);
             MockedStatic<ModelAssemblyFactory> factory = mockStatic(ModelAssemblyFactory.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            factory.when(() -> ModelAssemblyFactory.buildAssembly(any(), eq(false), eq(false))).thenAnswer(invocation -> {
                generation.incrementAndGet(); // A disconnect/reload while the expensive assembly was being built.
                return obsolete;
            });
            ClientModelManager.processModelData(mock(ClientModelInfo.class), "custom/obsolete", false, false);
            assertTrue(pending.isEmpty());
            assertEquals(1, cleanup.size(), "Rejected construction should schedule its resource cleanup");
        } finally {
            pending.clear();
        }
    }

    @Test
    void aLateQueuedAssemblyCannotReappearInTheNewCatalog() throws Exception {
        AtomicInteger generation = field("modelLoadGeneration");
        ConcurrentLinkedQueue<ClientModelManager.PendingModel> pending = field("pendingModelQueue");
        Map<String, ModelAssembly> originalCatalog = field("modelAssemblyMap");
        pending.clear();
        setField("modelAssemblyMap", Map.of());
        try {
            int oldGeneration = generation.getAndIncrement();
            ModelAssembly oldAssembly = mock(ModelAssembly.class);
            ModelAssembly newAssembly = mock(ModelAssembly.class);
            pending.add(new ClientModelManager.PendingModel(oldAssembly, "custom/model", oldGeneration));
            pending.add(new ClientModelManager.PendingModel(newAssembly, "custom/model", generation.get()));
            ClientModelManager.flushPendingModels();
            assertSame(newAssembly, ClientModelManager.getModelAssemblyMap().get("custom/model"));
            assertFalse(ClientModelManager.getModelAssemblyMap().containsValue(oldAssembly));
        } finally {
            pending.clear();
            setField("modelAssemblyMap", originalCatalog);
        }
    }

    @Test
    void replacingGeometryWithTheSameIdAndTextureReinitializesExactlyOnce() {
        Selection fixture = new Selection("custom/model", "skin");
        ModelAssembly oldAssembly = fixture.assembly("skin");
        ModelAssembly rebuiltAssembly = fixture.assembly("skin");
        fixture.current.set(oldAssembly);
        fixture.catalog.put("custom/model", rebuiltAssembly);

        assertTrue(fixture.apply("custom/model", "skin"));
        assertSame(rebuiltAssembly, fixture.current.get());
        assertFalse(fixture.apply("custom/model", "skin"));
        verify(fixture.capability, times(1)).initModelWithTexture("custom/model", "skin");
    }

    @Test
    void aRemovedModelFallsBackWithoutForgettingTheChoiceAndRestoresWhenItReturns() {
        Selection fixture = new Selection("custom/model", "skin");
        fixture.current.set(fixture.assembly("skin"));
        ModelAssembly defaultAssembly = fixture.assembly("default");
        fixture.catalog.put("default", defaultAssembly);

        assertTrue(fixture.apply("custom/model", "skin"));
        assertEquals("default", fixture.currentId.get());
        assertEquals(0, fixture.persisted.get(), "A temporarily absent file should not erase the saved selection");
        assertFalse(fixture.apply("custom/model", "skin"));

        ModelAssembly restored = fixture.assembly("skin");
        fixture.catalog.put("custom/model", restored);
        assertTrue(fixture.apply("custom/model", "skin"));
        assertSame(restored, fixture.current.get());
        assertFalse(fixture.apply("custom/model", "skin"));
        verify(fixture.capability, times(1)).initModelWithTexture("default", "default");
        verify(fixture.capability, times(1)).initModelWithTexture("custom/model", "skin");
    }

    @Test
    void removingATexturePersistsTheFallbackAndDoesNotRestartAnimationsEveryTick() {
        Selection fixture = new Selection("custom/model", "removed_skin");
        ModelAssembly rebuilt = fixture.assembly("new_skin");
        fixture.current.set(rebuilt);
        fixture.catalog.put("custom/model", rebuilt);
        AtomicReference<String> savedTexture = new AtomicReference<>("removed_skin");

        assertTrue(ClientModelManager.applySelection(fixture.capability, "custom/model", savedTexture.get(), fixture.catalog,
                (id, texture) -> { fixture.persisted.incrementAndGet(); savedTexture.set(texture); }));
        assertFalse(ClientModelManager.applySelection(fixture.capability, "custom/model", savedTexture.get(), fixture.catalog,
                (id, texture) -> fail("A valid stored fallback must not be written repeatedly")));
        assertEquals("new_skin", savedTexture.get());
        assertEquals(1, fixture.persisted.get());
        verify(fixture.capability, times(1)).initModelWithTexture("custom/model", "new_skin");
    }

    private static final class Selection {
        final PlayerCapability capability = mock(PlayerCapability.class);
        final Map<String, ModelAssembly> catalog = new HashMap<>();
        final AtomicReference<ModelAssembly> current = new AtomicReference<>();
        final AtomicReference<String> currentId;
        final AtomicReference<String> currentTexture;
        final AtomicInteger persisted = new AtomicInteger();

        Selection(String id, String texture) {
            currentId = new AtomicReference<>(id);
            currentTexture = new AtomicReference<>(texture);
            when(capability.getModelAssembly()).thenAnswer(ignored -> current.get());
            when(capability.getModelId()).thenAnswer(ignored -> currentId.get());
            when(capability.getCurrentTextureName()).thenAnswer(ignored -> currentTexture.get());
            doAnswer(invocation -> {
                String selected = invocation.getArgument(0);
                currentId.set(selected);
                currentTexture.set(invocation.getArgument(1));
                current.set(catalog.get(selected));
                return null;
            }).when(capability).initModelWithTexture(anyString(), anyString());
        }

        ModelAssembly assembly(String texture) {
            ModelAssembly model = mock(ModelAssembly.class);
            PlayerModelBundle bundle = mock(PlayerModelBundle.class);
            when(model.getAnimationBundle()).thenReturn(bundle);
            doReturn(new OrderedStringMap<>(new String[]{texture}, new AbstractTexture[]{mock(AbstractTexture.class)})).when(bundle).getTextures();
            ServerModelInfo info = mock(ServerModelInfo.class);
            ModelProperties properties = mock(ModelProperties.class);
            when(model.getModelData()).thenReturn(info);
            when(info.getModelProperties()).thenReturn(properties);
            when(properties.getDefaultTexture()).thenReturn(texture);
            return model;
        }

        boolean apply(String id, String texture) {
            return ClientModelManager.applySelection(capability, id, texture, catalog, (savedId, savedTexture) -> persisted.incrementAndGet());
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(String name) throws Exception {
        Field field = ClientModelManager.class.getDeclaredField(name);
        field.setAccessible(true);
        return (T) field.get(null);
    }

    private static void setField(String name, Object value) throws Exception {
        Field field = ClientModelManager.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}
