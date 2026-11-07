package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.model.ModelAssemblyFactory;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.model.cache.ModelBakeCache;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TexturePreparationTest {
    @TempDir Path directory;

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void sharedRawTextureReusesTextureAndAlphaAcrossPartsButNotAcrossBuilds() throws Exception {
        var raw = model();
        var sub = new RawYsmModel.RawSubEntity();
        sub.model = raw.mainEntity.mainModel;
        sub.matchIds = new String[]{"minecraft:arrow"};
        sub.textures.put("shared", raw.mainEntity.textures.get("selected"));
        raw.projectiles.add(sub);
        raw.vehicles.add(sub);
        var secondProjectile = new RawYsmModel.RawSubEntity();
        secondProjectile.model = sub.model;
        secondProjectile.matchIds = new String[]{"minecraft:snowball"};
        secondProjectile.textures.putAll(sub.textures);
        raw.projectiles.add(secondProjectile);
        try (var textures = mockConstruction(OuterFileTexture.class, (texture, context) ->
                when(texture.analyzeAlpha(anyBoolean())).thenAnswer(ignored -> alpha(128)))) {
            var first = YSMClientMapper.buildParsedBundle(raw, "fixture", null, "selected");
            OuterFileTexture shared = first.getMainModelData().getTextureMap().get("selected");
            assertSame(shared, first.getExtraItemModels()[0].getTexture());
            assertSame(shared, first.getVehicleModelFiles()[0].getTexture());
            verify(shared, times(1)).analyzeAlpha(true);
            assertEquals(2, textures.constructed().size());
            var primary = ModelAssemblyFactory.class.getDeclaredField("primaryAssembly");
            primary.setAccessible(true);
            var previous = primary.get(null);
            try (var players = mockConstruction(PlayerModelBundle.class, (player, context) ->
                    when(player.getMainAnimations()).thenReturn(Object2ReferenceMaps.emptyMap()))) {
                var assembly = ModelAssemblyFactory.buildAssembly(first, true, false);
                assertEquals(2, assembly.getTextures().size(), "Shared GPU resources have one assembly owner");
                assertEquals(2, assembly.getProjectileModels().size());
                assertEquals(1, assembly.getVehicleModels().size());
                assertThrows(UnsupportedOperationException.class, () -> assembly.getProjectileModels().clear());
                assertThrows(UnsupportedOperationException.class, () -> assembly.getVehicleModels().clear());
            } finally {
                primary.set(null, previous);
            }

            var second = YSMClientMapper.buildParsedBundle(raw, "fixture", null, "selected");
            assertNotSame(shared, second.getMainModelData().getTextureMap().get("selected"));
            assertEquals(4, textures.constructed().size());
        }
    }

    @Test
    void missingPreferredSkinFallsBackToTheAuthoredDefaultThenTheFirstSkin() throws Exception {
        var raw = model();
        for (String defaultSkin : List.of("selected", "missing")) {
            raw.properties.defaultTexture = defaultSkin;
            try (var textures = mockConstruction(OuterFileTexture.class, (texture, context) ->
                    when(texture.analyzeAlpha(anyBoolean())).thenAnswer(ignored -> alpha(255)))) {
                var result = YSMClientMapper.buildParsedBundle(raw, "fixture", null, "unknown");
                var expected = result.getMainModelData().getTextureMap().get(defaultSkin.equals("missing") ? "other" : defaultSkin);
                verify(expected).analyzeAlpha(true);
            }
        }
    }

    @Test
    void warmGeometrySkipsAllAlphaAnalysisButStillPreparesTheSelectedUpload() throws Exception {
        var raw = model();
        for (boolean warm : new boolean[]{false, true}) {
            var session = ModelBakeCache.open(directory, "fixture");
            try (var cache = mockStatic(ModelBakeCache.class, CALLS_REAL_METHODS);
                 var textures = mockConstruction(OuterFileTexture.class, (texture, context) ->
                         when(texture.analyzeAlpha(anyBoolean())).thenAnswer(ignored -> alpha(255)))) {
                cache.when(() -> ModelBakeCache.open(null, null)).thenReturn(session);
                var result = YSMClientMapper.buildParsedBundle(raw, "fixture", null, "selected");
                var selected = result.getMainModelData().getTextureMap().get("selected");
                verify(selected, atLeastOnce()).prepareAsync();
                for (var texture : textures.constructed()) {
                    verify(texture, times(warm ? 0 : 1)).analyzeAlpha(anyBoolean());
                }
            }
        }
    }

    @Test
    void failedBuildDiscardsEveryPrefetchedImageAndRestoresTheBuildScope() throws Exception {
        var raw = model();
        try (var textures = mockConstruction(OuterFileTexture.class, (texture, context) -> {
            when(texture.analyzeAlpha(anyBoolean())).thenAnswer(ignored -> alpha(255));
            if (context.getCount() == 2) when(texture.analyzeAlpha(true)).thenThrow(new AssertionError("fixture failure"));
        })) {
            assertThrows(AssertionError.class, () -> YSMClientMapper.buildParsedBundle(raw, "fixture", null, "selected"));
            for (var texture : textures.constructed()) verify(texture).discardPreparedImage();
            var rebuilt = YSMClientMapper.buildParsedBundle(raw, "fixture", null, "selected");
            assertEquals(4, textures.constructed().size());
            verify(rebuilt.getMainModelData().getTextureMap().get("selected")).analyzeAlpha(true);
        }
    }

    @Test
    void prefetchesBeforeConsumptionAndPrioritizesPixelsWithoutReorderingSkinIndices() throws Exception {
        OuterFileTexture hidden = texture(0), selected = texture(128), opaque = texture(255);
        var scanner = YSMClientMapper.analyzeTextures(List.of(hidden, selected, opaque), selected, 3);

        var order = inOrder(hidden, selected, opaque);
        order.verify(selected, atLeastOnce()).prepareAsync();
        order.verify(hidden).prepareAsync();
        order.verify(opaque).prepareAsync();
        order.verify(selected).analyzeAlpha(true);
        verify(hidden).analyzeAlpha(false);
        verify(opaque).analyzeAlpha(false);
        assertEquals(7, scanner.scan(face()));
        assertArrayEquals(new boolean[]{false, true, true}, scanner.getResults());

        var reference = new YSMClientMapper.TranslucencyScanner(new OuterFileTexture.AlphaData[]{
                alpha(0), alpha(128), alpha(255)}, 3);
        assertEquals(reference.scan(face()), scanner.fork(3).scan(face()));
        assertArrayEquals(reference.getResults(), scanner.getResults());
    }

    @Test
    void duplicateTextureReferencesAreAnalyzedOnceButKeepAllSkinSlots() throws Exception {
        OuterFileTexture shared = texture(128);
        var scanner = YSMClientMapper.analyzeTextures(List.of(shared, shared), shared, 2);
        verify(shared, times(1)).analyzeAlpha(true);
        assertEquals(7, scanner.scan(face()));
        assertArrayEquals(new boolean[]{true, true}, scanner.getResults());
    }

    @Test
    void aFailedTextureDoesNotPreventOtherSkinsFromInformingVisibility() throws Exception {
        OuterFileTexture broken = mock(OuterFileTexture.class), visible = texture(255);
        when(broken.analyzeAlpha(true)).thenThrow(new IOException("broken fixture"));
        var scanner = YSMClientMapper.analyzeTextures(List.of(broken, visible), broken, 2);
        assertEquals(YSMClientMapper.TranslucencyScanner.FLAG_VISIBLE, scanner.scan(face()));
        verify(visible).analyzeAlpha(false);
    }

    private static OuterFileTexture texture(int alpha) throws Exception {
        OuterFileTexture texture = mock(OuterFileTexture.class);
        when(texture.analyzeAlpha(anyBoolean())).thenAnswer(ignored -> alpha(alpha));
        return texture;
    }

    private static OuterFileTexture.AlphaData alpha(int value) {
        return new OuterFileTexture.AlphaData(1, 1, new byte[]{(byte) value});
    }

    private static RawYsmModel.RawFace face() {
        var face = new RawYsmModel.RawFace();
        face.u = new float[]{0, 1, 1, 0};
        face.v = new float[]{0, 0, 1, 1};
        return face;
    }

    private static RawYsmModel model() {
        var raw = new RawYsmModel();
        raw.mainEntity.mainModel = new RawYsmModel.RawGeometry();
        raw.mainEntity.mainModel.visibleBoundsOffset = new float[3];
        for (String name : List.of("other", "selected")) {
            var texture = new RawYsmModel.RawTexture();
            texture.name = name;
            texture.data = new byte[0];
            raw.mainEntity.textures.put(name, texture);
        }
        raw.properties.defaultTexture = "other";
        raw.properties.sha256 = "0".repeat(64);
        return raw;
    }
}
