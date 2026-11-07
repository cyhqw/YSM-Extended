package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.ModelResourceBundle;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModelReadinessTest {
    @BeforeAll
    static void bootstrap() { MinecraftTestBootstrap.initialize(); }

    @Test
    void previewBecomesReadyAfterUploadWithoutWorldTicksOrReinitialization() throws Exception {
        PlayerPreviewEntity preview = mock(PlayerPreviewEntity.class, CALLS_REAL_METHODS);
        Player dummy = mock(Player.class);
        var field = AnimatableEntity.class.getDeclaredField("entity");
        field.setAccessible(true);
        field.set(preview, dummy);
        ModelAssembly assembly = assembly();
        IResourceLocatable texture = mock(IResourceLocatable.class);
        when(texture.getResourceLocation()).thenReturn(Optional.empty());
        doNothing().when(preview).onModelLoaded(any());
        doNothing().when(preview).initAnimationControllers(any(), any());
        try (var models = mockStatic(ClientModelManager.class); var uploads = mockStatic(UploadManager.class)) {
            models.when(() -> ClientModelManager.getModelContext("preview")).thenReturn(Optional.of(assembly));
            uploads.when(() -> UploadManager.getOrCreateLocatableWithSize(any(), eq(false), eq(300))).thenReturn(texture);
            preview.initModelWithTexture("preview", "skin");
            assertFalse(preview.isModelReady());

            when(texture.getResourceLocation()).thenReturn(Optional.of(Identifier.fromNamespaceAndPath("test", "skin")));
            preview.tickModel();
            assertEquals(0, dummy.tickCount);
            assertTrue(preview.isModelReady());
            assertSame(assembly, preview.getModelAssembly());
            preview.tickModel();
            verify(preview, times(1)).onModelLoaded(assembly);
        }
    }

    @Test
    void fallbackKeepsTheRequestedTextureUntilTheActualModelIsAvailable() throws Exception {
        CustomPlayerEntity player = mock(CustomPlayerEntity.class, CALLS_REAL_METHODS);
        Player entity = mock(Player.class);
        var field = AnimatableEntity.class.getDeclaredField("entity");
        field.setAccessible(true);
        field.set(player, entity);
        ModelAssembly fallback = assembly();
        IResourceLocatable texture = () -> Optional.of(Identifier.fromNamespaceAndPath("test", "fallback"));
        doNothing().when(player).onModelLoaded(any());
        doNothing().when(player).initAnimationControllers(any(), any());
        doAnswer(call -> player.new TexturedModelWrapper(call.getArgument(0), call.getArgument(1), false, false, 200))
                .when(player).buildRenderShape(any(), anyBoolean());
        try (var minecraft = mockStatic(Minecraft.class); var models = mockStatic(ClientModelManager.class);
             var uploads = mockStatic(UploadManager.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(mock(Minecraft.class));
            models.when(ClientModelManager::getLocalModelContext).thenReturn(fallback);
            uploads.when(() -> UploadManager.getOrCreateLocatableWithSize(any(), eq(false), eq(200))).thenReturn(texture);
            player.initModelWithTexture("pending", "selected_skin");
            assertFalse(player.isModelReady());
            assertEquals("selected_skin", player.currentTextureName);
            entity.tickCount++;
            player.tickModel();
            models.verify(() -> ClientModelManager.requestUsedModel("pending", false, "selected_skin"), times(2));
        }
    }

    private static ModelAssembly assembly() {
        ModelAssembly assembly = mock(ModelAssembly.class);
        PlayerModelBundle bundle = mock(PlayerModelBundle.class);
        when(assembly.getAnimationBundle()).thenReturn(bundle);
        AbstractTexture texture = mock(AbstractTexture.class);
        doReturn(new OrderedStringMap<>(new String[]{"skin"}, new AbstractTexture[]{texture})).when(bundle).getTextures();
        when(bundle.getDefaultTexture()).thenReturn(texture);
        ModelResourceBundle expressions = mock(ModelResourceBundle.class);
        when(assembly.getExpressionCache()).thenReturn(expressions);
        when(expressions.getEvents()).thenReturn(new Object2ReferenceOpenHashMap<>());
        return assembly;
    }
}
