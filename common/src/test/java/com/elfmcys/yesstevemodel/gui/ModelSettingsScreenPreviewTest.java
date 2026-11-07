package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.renderer.CustomPlayerRenderer;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModelSettingsScreenPreviewTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void playerPreviewUsesTypedExtractionAndRestoresScissorBeforeTheNextLayer() {
        CustomPlayerEntity player = mock(CustomPlayerEntity.class);
        CustomPlayerRenderer renderer = mock(CustomPlayerRenderer.class);
        GuiGraphicsExtractor graphics = mock(GuiGraphicsExtractor.class);
        Harness screen = screen(player);
        try (var renderers = mockStatic(RendererManager.class);
             var previews = mockStatic(ModelPreviewRenderer.class)) {
            renderers.when(RendererManager::getPlayerRenderer).thenReturn(renderer);

            screen.renderExtras(graphics, 0, 0, .25f);

            previews.verify(() -> ModelPreviewRenderer.renderPlayerPreview(graphics, 0, 0,
                    90, 0, 200, .25f, player, renderer));
            var order = inOrder(graphics);
            order.verify(graphics).enableScissor(0, 0, 0, 0);
            order.verify(graphics).disableScissor();
            order.verify(graphics).nextStratum();
        }
    }

    @Test
    void failedExtractionStillRestoresTheScissorWithoutSwallowingTheFailure() {
        CustomPlayerEntity player = mock(CustomPlayerEntity.class);
        CustomPlayerRenderer renderer = mock(CustomPlayerRenderer.class);
        GuiGraphicsExtractor graphics = mock(GuiGraphicsExtractor.class);
        Harness screen = screen(player);
        IllegalStateException failure = new IllegalStateException("extraction failed");
        try (var renderers = mockStatic(RendererManager.class);
             var previews = mockStatic(ModelPreviewRenderer.class)) {
            renderers.when(RendererManager::getPlayerRenderer).thenReturn(renderer);
            previews.when(() -> ModelPreviewRenderer.renderPlayerPreview(graphics, 0, 0,
                    90, 0, 200, .25f, player, renderer)).thenThrow(failure);

            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> screen.renderExtras(graphics, 0, 0, .25f)));

            verify(graphics).enableScissor(0, 0, 0, 0);
            verify(graphics).disableScissor();
            verify(graphics, never()).nextStratum();
        }
    }

    @Test
    void nonPlayerModelsDoNotAcquireAPlayerRendererOrOpenAScissor() {
        GuiGraphicsExtractor graphics = mock(GuiGraphicsExtractor.class);
        Harness screen = screen(mock(AnimatableEntity.class));
        try (var renderers = mockStatic(RendererManager.class);
             var previews = mockStatic(ModelPreviewRenderer.class)) {
            screen.renderExtras(graphics, 0, 0, .25f);

            renderers.verifyNoInteractions();
            previews.verifyNoInteractions();
            verify(graphics, never()).enableScissor(anyInt(), anyInt(), anyInt(), anyInt());
        }
    }

    private static Harness screen(AnimatableEntity<?> animatable) {
        Minecraft client = mock(Minecraft.class);
        client.player = mock(LocalPlayer.class);
        try (var minecraft = mockStatic(Minecraft.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            return new Harness(animatable);
        }
    }

    private static final class Harness extends ModelSettingsScreen {
        Harness(AnimatableEntity<?> animatable) {
            super(mock(ModelAssembly.class), animatable, null, null);
        }
    }
}
