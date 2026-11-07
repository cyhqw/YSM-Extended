package com.elfmcys.yesstevemodel.compat.touhoulittlemaid;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import net.minecraft.client.renderer.texture.AbstractTexture;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MaidRenderingTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void unavailableLocalModelRetainsTheExternalRenderer() {
        try (Fixture fixture = new Fixture()) {
            fixture.models.when(() -> ClientModelManager.getModelContext("maid_model")).thenReturn(Optional.empty());
            assertNull(MaidRendering.replacement(fixture.entity));
            fixture.bridge.verifyNoInteractions();
        }
    }

    @Test
    void unavailableTextureDoesNotReplaceTheMaidWithAnotherSkin() {
        try (Fixture fixture = new Fixture()) {
            fixture.api.when(() -> OptionalClientAccess.call(fixture.entity, "getYsmModelTexture")).thenReturn("missing.png");
            assertNull(MaidRendering.replacement(fixture.entity));
            fixture.bridge.verifyNoInteractions();
        }
    }

    @Test
    void onlyAReadyLocalModelCanBeDispatched() {
        try (Fixture fixture = new Fixture()) {
            MaidClientModel state = mock(MaidClientModel.class);
            fixture.bridge.when(() -> MaidCapabilityBridge.get(fixture.entity)).thenReturn(Optional.of(state));
            when(state.isModelReady()).thenReturn(false, true);
            assertTrue(MaidRendering.model(fixture.entity).isEmpty(), "Pending texture uploads keep the original renderer");
            assertSame(state, MaidRendering.model(fixture.entity).orElseThrow());
            verify(state, times(2)).initModelWithTexture("maid_model", "skin.png");
        }
    }

    @Test
    void resourceReplacementRefreshesEvenWithinTheSameGameTick() {
        try (Fixture fixture = new Fixture()) {
            MaidClientModel state = mock(MaidClientModel.class);
            when(state.getModelId()).thenReturn("maid_model");
            state.currentTextureName = "skin.png";
            when(state.getModelAssembly()).thenReturn(mock(ModelAssembly.class));
            when(state.isModelReady()).thenReturn(true);
            fixture.bridge.when(() -> MaidCapabilityBridge.get(fixture.entity)).thenReturn(Optional.of(state));
            assertSame(state, MaidRendering.model(fixture.entity).orElseThrow());
            verify(state).initModelWithTexture("maid_model", "skin.png");
            verify(state, never()).tickModel();
        }
    }

    @Test
    void repeatedRendererSelectionDoesNotTickOrReinitializeTheModel() {
        try (Fixture fixture = new Fixture()) {
            MaidClientModel state = mock(MaidClientModel.class);
            when(state.getModelId()).thenReturn("maid_model");
            state.currentTextureName = "skin.png";
            when(state.getModelAssembly()).thenReturn(fixture.assembly);
            when(state.isModelReady()).thenReturn(true);
            fixture.bridge.when(() -> MaidCapabilityBridge.get(fixture.entity)).thenReturn(Optional.of(state));

            assertSame(state, MaidRendering.model(fixture.entity).orElseThrow());
            assertSame(state, MaidRendering.model(fixture.entity).orElseThrow());

            verify(state, never()).initModelWithTexture(anyString(), anyString());
            verify(state, never()).tickModel();
        }
    }

    @Test
    void nonMaidAndServerEntitiesNeverCreateClientAnimationState() {
        try (Fixture fixture = new Fixture()) {
            fixture.maid.when(() -> MaidClient.isYsmMaid(fixture.entity)).thenReturn(false);
            assertTrue(MaidRendering.model(fixture.entity).isEmpty());
            fixture.maid.when(() -> MaidClient.isYsmMaid(fixture.entity)).thenReturn(true);
            when(fixture.level.isClientSide()).thenReturn(false);
            assertTrue(MaidRendering.model(fixture.entity).isEmpty());
            fixture.bridge.verifyNoInteractions();
            fixture.models.verifyNoInteractions();
        }
    }

    private static final class Fixture implements AutoCloseable {
        final LivingEntity entity = mock(LivingEntity.class);
        final Level level = mock(Level.class);
        final ModelAssembly assembly = mock(ModelAssembly.class);
        final MockedStatic<YesSteveModel> ysm = mockStatic(YesSteveModel.class);
        final MockedStatic<MaidClient> maid = mockStatic(MaidClient.class);
        final MockedStatic<ClientModelManager> models = mockStatic(ClientModelManager.class);
        final MockedStatic<MaidCapabilityBridge> bridge = mockStatic(MaidCapabilityBridge.class);
        final MockedStatic<OptionalClientAccess> api = mockStatic(OptionalClientAccess.class, CALLS_REAL_METHODS);

        Fixture() {
            when(entity.level()).thenReturn(level);
            when(level.isClientSide()).thenReturn(true);
            ysm.when(YesSteveModel::isAvailable).thenReturn(true);
            maid.when(() -> MaidClient.isYsmMaid(entity)).thenReturn(true);
            api.when(() -> OptionalClientAccess.call(entity, "getYsmModelId")).thenReturn("maid_model");
            api.when(() -> OptionalClientAccess.call(entity, "getYsmModelTexture")).thenReturn("skin.png");
            PlayerModelBundle bundle = mock(PlayerModelBundle.class);
            when(assembly.getAnimationBundle()).thenReturn(bundle);
            doReturn(new OrderedStringMap<>(new String[]{"skin.png"}, new AbstractTexture[]{mock(AbstractTexture.class)})).when(bundle).getTextures();
            models.when(() -> ClientModelManager.getModelContext("maid_model")).thenReturn(Optional.of(assembly));
        }

        @Override
        public void close() {
            api.close();
            bridge.close();
            models.close();
            maid.close();
            ysm.close();
        }
    }
}
