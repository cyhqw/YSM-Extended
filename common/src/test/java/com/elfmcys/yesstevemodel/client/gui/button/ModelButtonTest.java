package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.metadata.ModelDisplayAssets;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.resource.models.ModelProperties;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.sounds.SoundManager;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ModelButtonTest {
    private static final String MODEL_ID = "fixture/selected_model";
    private static final String TEXTURE_ID = "selected_texture.png";
    private static final MouseButtonEvent CLICK = new MouseButtonEvent(4, 4, new MouseButtonInfo(0, 0));

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void catalogReadyWithNoPreviewAssemblyRequestsLoading(boolean connected) {
        try (Fixture fixture = new Fixture()) {
            fixture.network.when(NetworkHandler::isClientConnected).thenReturn(connected);
            when(fixture.preview.isModelReady()).thenReturn(false);
            when(fixture.preview.getModelAssembly()).thenReturn(null);

            assertDoesNotThrow(() -> fixture.button.onPress(CLICK));

            fixture.assertSelectionRequest(null);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void previewAssemblyWithoutReadyRenderResourcesRequestsDefaultTexture(boolean connected) {
        try (Fixture fixture = new Fixture()) {
            fixture.network.when(NetworkHandler::isClientConnected).thenReturn(connected);
            when(fixture.preview.isModelReady()).thenReturn(false);

            fixture.button.onPress(CLICK);

            fixture.assertSelectionRequest(null);
        }
    }

    @Test
    void pendingCatalogStillAcceptsSelectionOfAReadyPreview() {
        try (Fixture fixture = new Fixture()) {
            fixture.models.when(() -> ClientModelManager.isModelPending(MODEL_ID)).thenReturn(true);

            fixture.button.onPress(CLICK);

            fixture.assertSelectionRequest(TEXTURE_ID);
        }
    }

    @Test
    void readyServerSelectionDelegatesWithoutChangingPlayerState() {
        try (Fixture fixture = new Fixture()) {
            fixture.button.onPress(CLICK);

            fixture.assertSelectionRequest(TEXTURE_ID);
        }
    }

    @Test
    void selectionUsesTargetModelInsteadOfStalePreviewModel() {
        try (Fixture fixture = new Fixture()) {
            when(fixture.preview.getModelId()).thenReturn("fixture/previous_model");

            fixture.button.onPress(CLICK);

            fixture.assertSelectionRequest(TEXTURE_ID);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readyClientOnlySelectionPreservesModelAndTexture(boolean forced) {
        try (Fixture fixture = new Fixture()) {
            fixture.network.when(NetworkHandler::isClientConnected).thenReturn(forced);
            fixture.mode.when(ClientOnlyMode::isForced).thenReturn(forced);

            fixture.button.onPress(CLICK);

            fixture.assertSelectionRequest(TEXTURE_ID);
        }
    }

    @Test
    void subsequentClickUsesTextureOnceThePreviewBecomesReady() {
        try (Fixture fixture = new Fixture()) {
            when(fixture.preview.isModelReady()).thenReturn(false);
            when(fixture.preview.getModelAssembly()).thenReturn(null);
            fixture.button.onPress(CLICK);
            fixture.assertSelectionRequest(null);

            when(fixture.preview.getModelAssembly()).thenReturn(fixture.assembly);
            when(fixture.preview.isModelReady()).thenReturn(true);
            fixture.button.onPress(CLICK);

            fixture.assertSelectionRequest(TEXTURE_ID);
        }
    }

    @Test
    void nativeMouseEventSelectsAnUnlockedReadyModel() {
        try (Fixture fixture = new Fixture()) {
            when(fixture.client.getSoundManager()).thenReturn(mock(SoundManager.class));

            assertTrue(fixture.button.mouseClicked(CLICK, false));

            fixture.assertSelectionRequest(TEXTURE_ID);
        }
    }

    @Test
    void authLockedModelDoesNotConsumeMouseEventsOrSelectFromTheKeyboard() {
        try (Fixture fixture = new Fixture(true)) {
            assertFalse(fixture.button.mouseClicked(CLICK, false));
            fixture.button.onPress(CLICK);

            fixture.assertNoSelection();
            verify(fixture.client, never()).getSoundManager();
        }
    }

    @Test
    void nativeMouseHitTestingAndButtonFilteringRemainIntact() {
        try (Fixture fixture = new Fixture()) {
            assertFalse(fixture.button.mouseClicked(new MouseButtonEvent(60, 4, new MouseButtonInfo(0, 0)), false));
            assertFalse(fixture.button.mouseClicked(new MouseButtonEvent(4, 4, new MouseButtonInfo(1, 0)), false));

            fixture.assertNoSelection();
            verify(fixture.client, never()).getSoundManager();
        }
    }

    private static final class Fixture implements AutoCloseable {
        final Minecraft client = mock(Minecraft.class);
        final LocalPlayer player = mock(LocalPlayer.class);
        final PlayerCapability capability = mock(PlayerCapability.class);
        final PlayerPreviewEntity preview = mock(PlayerPreviewEntity.class);
        final ModelAssembly assembly = mock(ModelAssembly.class);
        final MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class);
        final MockedStatic<ClientModelManager> models = mockStatic(ClientModelManager.class);
        final MockedStatic<PlayerCapability> capabilities = mockStatic(PlayerCapability.class);
        final MockedStatic<ClientOnlyMode> mode = mockStatic(ClientOnlyMode.class);
        final MockedStatic<NetworkHandler> network = mockStatic(NetworkHandler.class);
        final MockedStatic<ClientOnlySelection> selection = mockStatic(ClientOnlySelection.class);
        final ModelButton button;

        Fixture() {
            this(false);
        }

        Fixture(boolean authLocked) {
            client.player = player;
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            capabilities.when(() -> PlayerCapability.get(player)).thenReturn(Optional.of(capability));
            network.when(NetworkHandler::isClientConnected).thenReturn(true);
            when(capability.getModelId()).thenReturn(MODEL_ID);
            when(capability.getCurrentTextureName()).thenReturn(TEXTURE_ID);
            when(preview.getModelId()).thenReturn(MODEL_ID);
            when(preview.getCurrentTextureName()).thenReturn(TEXTURE_ID);
            when(preview.getModelAssembly()).thenReturn(assembly);
            when(preview.isModelReady()).thenReturn(true);

            ServerModelInfo modelData = mock(ServerModelInfo.class);
            when(modelData.getModelProperties()).thenReturn(mock(ModelProperties.class));
            when(assembly.getModelData()).thenReturn(modelData);
            when(assembly.getTextureRegistry()).thenReturn(mock(ModelDisplayAssets.class));
            PlayerModelBundle animations = mock(PlayerModelBundle.class);
            when(animations.getMainAnimations()).thenReturn(Object2ReferenceMaps.emptyMap());
            when(assembly.getAnimationBundle()).thenReturn(animations);
            button = new ModelButton(0, 0, authLocked, preview, assembly, MODEL_ID);
        }

        void assertNoSelection() {
            models.verify(() -> ClientModelManager.selectModel(anyString(), any()), never());
            assertNoDirectSelection();
        }

        void assertSelectionRequest(String texture) {
            models.verify(() -> ClientModelManager.selectModel(MODEL_ID, texture));
            assertNoDirectSelection();
        }

        // Loading, local persistence and server confirmation now belong to ClientModelManager.
        void assertNoDirectSelection() {
            verifyNoInteractions(capability);
            selection.verifyNoInteractions();
            network.verify(() -> NetworkHandler.sendToServer(any()), never());
        }

        @Override
        public void close() {
            selection.close();
            network.close();
            mode.close();
            capabilities.close();
            models.close();
            minecraft.close();
        }
    }
}
