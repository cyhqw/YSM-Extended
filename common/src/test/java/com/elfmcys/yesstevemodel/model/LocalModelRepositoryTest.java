package com.elfmcys.yesstevemodel.model;

import dev.architectury.platform.Platform;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LocalModelRepositoryTest {
    @TempDir static Path config;
    @TempDir Path resources;
    private org.mockito.MockedStatic<Platform> platform;
    private dev.architectury.platform.Mod mod;

    @BeforeEach
    void builtinResources() {
        platform = mockStatic(Platform.class);
        platform.when(Platform::getConfigFolder).thenReturn(config);
        mod = mock(dev.architectury.platform.Mod.class);
        platform.when(() -> Platform.getMod("yes_steve_model")).thenReturn(mod);
        when(mod.findResource("assets", "yes_steve_model", "builtin")).thenReturn(java.util.Optional.of(resources));
    }

    @AfterEach
    void closePlatform() { platform.close(); }

    @BeforeAll
    static void setup() throws Exception {
        MinecraftTestBootstrap.initialize();
        try (var platform = mockStatic(Platform.class)) {
            platform.when(Platform::getConfigFolder).thenReturn(config);
            assertEquals(config.resolve("yes_steve_model"), LocalModelRepository.FOLDER);
        }
        Files.createDirectories(LocalModelRepository.CUSTOM);
        Files.createDirectories(LocalModelRepository.CACHE_LOCAL);
        LocalModelRepository.cacheKey = new byte[56];
    }

    @Test
    void unchangedWarmCatalogReusesMetadataAndCacheObjectsWithoutRewritingThem() throws Exception {
        writeModel("warm-catalog");
        scan(false);
        var cold = LocalModelRepository.findSelectedCachedModel("warm-catalog");
        assertNotNull(cold);
        var cacheModified = Files.getLastModifiedTime(cold.cacheFile());
        var catalogModified = Files.getLastModifiedTime(LocalModelRepository.CACHE_CATALOG_FILE);
        assertTrue(LocalModelRepository.canReuseLoadedModels());

        scan(false);

        var warm = LocalModelRepository.findSelectedCachedModel("warm-catalog");
        assertNotNull(warm);
        assertSame(cold.model(), warm.model());
        assertEquals(cold.revision(), warm.revision());
        assertEquals(cacheModified, Files.getLastModifiedTime(warm.cacheFile()));
        assertEquals(catalogModified, Files.getLastModifiedTime(LocalModelRepository.CACHE_CATALOG_FILE));
    }

    @Test
    void selectedSourceCanBeValidatedBeforeAnUnrelatedBrokenModelIsScanned() throws Exception {
        Path selected = writeModel("selected");
        scan(false);
        var original = LocalModelRepository.findSelectedCachedModel("selected");
        assertNotNull(original);
        Path unrelated = Files.createDirectories(LocalModelRepository.CUSTOM.resolve("unrelated"));
        Files.writeString(unrelated.resolve("ysm.json"), "{broken");
        assertNotNull(LocalModelRepository.findSelectedCachedModel("selected"));
        Files.writeString(selected.resolve("main.animation.json"), "{broken");
        assertNull(LocalModelRepository.findSelectedCachedModel("selected"), "An edited selected model must not use the old resources");
    }

    @Test
    void explicitReloadReadsChangesWithPreservedSizeAndTimestampAndDeletionRejectsTheFastPath() throws Exception {
        Path folder = writeModel("editable");
        scan(false);
        var original = LocalModelRepository.findSelectedCachedModel("editable");
        assertNotNull(original);
        Path animation = folder.resolve("main.animation.json");
        var time = Files.getLastModifiedTime(animation);
        long size = Files.size(animation);
        Files.writeString(animation, animation(2));
        assertEquals(size, Files.size(animation));
        Files.setLastModifiedTime(animation, time);
        scan(true);
        var edited = LocalModelRepository.findSelectedCachedModel("editable");
        assertNotNull(edited);
        assertNotEquals(original.revision(), edited.revision());
        Files.delete(animation);
        assertNull(LocalModelRepository.findSelectedCachedModel("editable"));
    }

    @Test
    void aModelInsideAZipUsesTheArchiveAsItsSourceAndCacheMutationRejectsReuse() throws Exception {
        Path folder = writeModel("zip-source");
        Path archive = LocalModelRepository.CUSTOM.resolve("pack.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            try (var files = Files.list(folder)) {
                for (Path file : files.toList()) {
                    zip.putNextEntry(new ZipEntry("nested/" + file.getFileName()));
                    Files.copy(file, zip);
                    zip.closeEntry();
                }
            }
        }
        scan(false);
        var zipped = LocalModelRepository.findSelectedCachedModel("nested");
        assertNotNull(zipped, "Archive entries must remember the archive path, not an imaginary disk folder");
        Files.write(zipped.cacheFile(), new byte[]{1});
        assertNull(LocalModelRepository.findSelectedCachedModel("nested"));
        Files.delete(archive);
        assertNull(LocalModelRepository.findSelectedCachedModel("nested"));
    }

    private static void scan(boolean force) {
        AtomicReference<ModelLoadResult> result = new AtomicReference<>();
        assertTrue(LocalModelRepository.loadModels(force, result::set));
        assertTrue(result.get().isSuccess());
    }

    @Test
    void selectedBuiltinIsPublishedBeforeItsPackInventoryAndRetainsTheSameSource() throws Exception {
        String id = "priority-builtin/selected";
        writeModel(resources, id);
        Files.writeString(resources.resolve("priority-builtin/ysm-pack.json"), "{\"name\":\"Priority Pack\"}");
        AtomicReference<ModelCatalogEntry> first = new AtomicReference<>();
        var entries = LocalModelRepository.discoverModels(false, id, entry -> {
            if (first.compareAndSet(null, entry)) {
                assertFalse(LocalModelRepository.getPacks().containsKey("priority-builtin/"),
                        "The equipped builtin must not wait for pack metadata scanning");
            }
        });
        assertNotNull(first.get());
        assertSame(first.get(), entries.get(id), "Finishing discovery must not replace the active priority source");
        assertEquals("built", ((LocalModelRepository.DiscoveredSource) first.get().source()).group());
    }

    @Test
    void coldDiscoveryDoesNotParseOrCacheUnrequestedModels() throws Exception {
        Path target = writeModel("cold-target");
        Files.writeString(target.resolve("main.animation.json"), animation(7));
        for (int i = 0; i < 10; i++) writeModel("unused-cold-" + i);
        Path invalid = Files.createDirectories(LocalModelRepository.CUSTOM.resolve("unused-invalid"));
        Files.writeString(invalid.resolve("ysm.json"), "{broken");
        Files.write(LocalModelRepository.CUSTOM.resolve("unused-encrypted.ysm"), new byte[]{1, 2, 3});
        long before = cacheObjects();
        AtomicReference<ModelCatalogEntry> early = new AtomicReference<>();
        var entries = LocalModelRepository.discoverModels(false, "cold-target", early::set);
        assertNotNull(early.get());
        assertNull(entries.get("cold-target").metadata());
        assertEquals(ModelCatalogEntry.State.DISCOVERED, entries.get("unused-invalid").state());
        assertEquals(before, cacheObjects(), "Listing must not create any model cache");
        var resolved = LocalModelRepository.resolveSource((LocalModelRepository.DiscoveredSource) early.get().source());
        LocalModelRepository.publishResolved(resolved);
        assertNotNull(resolved.cached());
        assertEquals(before + 1, cacheObjects(), "Only the requested model is cached");
        assertNull(entries.get("unused-cold-0").metadata());
        assertThrows(UnsupportedOperationException.class, entries::clear);
    }

    @Test
    void discoveredZipCanBeReopenedAndForcedRefreshDetectsPreservedTimestamps() throws Exception {
        Path folder = writeModel("discovered-edit");
        Path zipFile = LocalModelRepository.CUSTOM.resolve("discovered-zip.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipFile)); var files = Files.list(folder)) {
            for (Path file : files.toList()) {
                zip.putNextEntry(new ZipEntry(file.getFileName().toString()));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
        var entries = LocalModelRepository.discoverModels(false, null, entry -> {});
        var zipped = (LocalModelRepository.DiscoveredSource) entries.get("discovered-zip").source();
        assertEquals("/", zipped.archiveEntry());
        assertTrue(zipped.file().getFileSystem().isOpen());
        assertNotNull(LocalModelRepository.resolveSource(zipped).cached());
        var source = (LocalModelRepository.DiscoveredSource) entries.get("discovered-edit").source();
        var original = LocalModelRepository.resolveSource(source);
        LocalModelRepository.publishResolved(original);
        Path animation = folder.resolve("main.animation.json");
        var timestamp = Files.getLastModifiedTime(animation);
        Files.writeString(animation, animation(2));
        Files.setLastModifiedTime(animation, timestamp);
        var refreshed = LocalModelRepository.discoverModels(true, null, entry -> {});
        var changed = LocalModelRepository.resolveSource((LocalModelRepository.DiscoveredSource) refreshed.get("discovered-edit").source());
        assertNotEquals(original.cached().revision(), changed.cached().revision());
    }

    private static long cacheObjects() throws Exception {
        if (!Files.isDirectory(LocalModelRepository.CACHE_INTERNAL)) return 0;
        try (var files = Files.walk(LocalModelRepository.CACHE_INTERNAL)) {
            return files.filter(path -> path.toString().endsWith(".ymc")).count();
        }
    }

    @Test
    void discoveryPrunesDeletedSourceMetadataAndUnusedFilesWithoutParsingOtherModels() throws Exception {
        Path folder = writeModel("removed-from-discovery");
        var entries = LocalModelRepository.discoverModels(false, null, entry -> {});
        var resolved = LocalModelRepository.resolveSource((LocalModelRepository.DiscoveredSource) entries.get("removed-from-discovery").source());
        LocalModelRepository.publishResolved(resolved);
        Path orphan = LocalModelRepository.CACHE_INTERNAL.resolve("objects/" + "e".repeat(64) + ".ymc");
        Files.writeString(orphan, "old unreferenced cache");
        try (var files = Files.list(folder)) {
            for (Path file : files.toList()) Files.delete(file);
        }
        Files.delete(folder);
        LocalModelRepository.discoverModels(false, null, entry -> {});
        assertFalse(LocalModelRepository.getExportSources().containsKey("removed-from-discovery"));
        assertFalse(Files.exists(orphan));
        assertTrue(Files.exists(resolved.cached().cacheFile()), "A worker may still be consuming this session's cache");
    }

    @Test
    void unreadableArchiveDoesNotPruneThePreviousCatalogOrItsCaches() throws Exception {
        writeModel("incomplete-discovery");
        var entries = LocalModelRepository.discoverModels(false, null, entry -> {});
        var resolved = LocalModelRepository.resolveSource((LocalModelRepository.DiscoveredSource) entries.get("incomplete-discovery").source());
        LocalModelRepository.publishResolved(resolved);
        var before = Files.readString(LocalModelRepository.CACHE_CATALOG_FILE);
        Path orphan = LocalModelRepository.CACHE_INTERNAL.resolve("objects/" + "f".repeat(64) + ".ymc");
        Files.writeString(orphan, "not safe to collect during incomplete discovery");
        Path broken = LocalModelRepository.CUSTOM.resolve("incomplete-discovery.zip");
        Files.writeString(broken, "not a zip");
        try {
            LocalModelRepository.discoverModels(false, null, entry -> {});
            assertEquals(before, Files.readString(LocalModelRepository.CACHE_CATALOG_FILE));
            assertTrue(Files.exists(orphan));
        } finally { Files.delete(broken); Files.deleteIfExists(orphan); }
    }

    @Test
    void malformedPersistedCatalogDoesNotTurnAllCachesIntoOrphans() throws Exception {
        Path catalog = LocalModelRepository.CACHE_CATALOG_FILE;
        String previous = Files.exists(catalog) ? Files.readString(catalog) : null;
        Path orphan = LocalModelRepository.CACHE_INTERNAL.resolve("objects/" + "d".repeat(64) + ".ymc");
        Files.createDirectories(orphan.getParent());
        Files.writeString(orphan, "unknown reference while catalog is damaged");
        Files.writeString(catalog, "{}");
        try {
            LocalModelRepository.collectUnusedCaches();
            assertTrue(Files.exists(orphan));
            LocalModelRepository.discoverModels(false, null, entry -> {});
            assertTrue(Files.exists(orphan));
            assertEquals("{}", Files.readString(catalog));
        } finally {
            if (previous != null) Files.writeString(catalog, previous);
            else Files.delete(catalog);
            Files.deleteIfExists(orphan);
        }
    }

    @Test
    void builtinJarDiscoveryResolutionOverridesAndBlacklistNeverRecreateBuilt() throws Exception {
        writeModel(resources, "group/direct");
        writeModel(resources, "default");
        Path pack = resources.resolve("group/ysm-pack.json");
        Files.writeString(pack, "{\"name\":\"Builtin Pack\"}");
        Path archive = config.resolve("builtin-fixture.jar");
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive)); var files = Files.walk(resources)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new ZipEntry("builtin/" + resources.relativize(file).toString().replace('\\', '/')));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
        Path blacklist = LocalModelRepository.FOLDER.resolve("blacklist.txt");
        String oldRules = Files.exists(blacklist) ? Files.readString(blacklist) : null;
        try (var jar = java.nio.file.FileSystems.newFileSystem(archive, java.util.Map.of())) {
            when(mod.findResource("assets", "yes_steve_model", "builtin")).thenReturn(java.util.Optional.of(jar.getPath("/builtin")));
            LocalModelRepository.reloadPacks();
            var entries = LocalModelRepository.discoverModels(false, null, entry -> {});
            var source = (LocalModelRepository.DiscoveredSource) entries.get("group/direct").source();
            assertEquals("built", source.group());
            assertNotNull(source.builtin());
            assertEquals("jar", source.file().toUri().getScheme());
            assertEquals("Builtin Pack", LocalModelRepository.getPacks().get("group/").name);
            var cold = LocalModelRepository.resolveSource(source);
            LocalModelRepository.publishResolved(cold);
            var warm = LocalModelRepository.resolveSource(source);
            assertEquals(cold.cached().revision(), warm.cached().revision());
            assertNotNull(LocalModelRepository.findSelectedCachedModel("group/direct"));
            assertTrue(LocalModelRepository.getExportSources().containsKey("group/direct"));
            Files.writeString(blacklist, ".*\n");
            var filtered = LocalModelRepository.discoverModels(true, null, entry -> {});
            assertFalse(filtered.containsKey("group/direct"));
            assertTrue(filtered.containsKey("default"));
            Path custom = writeModel("group/direct");
            var overridden = LocalModelRepository.discoverModels(true, null, entry -> {});
            assertEquals("custom", ((LocalModelRepository.DiscoveredSource) overridden.get("group/direct").source()).group());
            try (var files = Files.list(custom)) { for (Path file : files.toList()) Files.delete(file); }
            Files.delete(custom);
            assertFalse(Files.exists(LocalModelRepository.FOLDER.resolve("built")));
            assertTrue(jar.isOpen());
        } finally {
            if (oldRules == null) Files.deleteIfExists(blacklist); else Files.writeString(blacklist, oldRules);
        }
    }

    @Test
    void serverLoadsBuiltinSourcesWithAuthPriorityAndKeepsTheExportFormat() throws Exception {
        Path builtin = writeModel(resources, "server/direct");
        Files.writeString(builtin.resolve("main.animation.json"), animation(3));
        writeModel(resources, "server/override");
        writeModel("server/override");
        Path authorized = writeModel(ServerModelManager.AUTH, "server/override");
        Files.writeString(authorized.resolve("main.animation.json"), animation(9));
        ServerModelManager.reloadPacks();
        try (var game = mockStatic(dev.architectury.utils.GameInstance.class)) {
            AtomicReference<ModelLoadResult> result = new AtomicReference<>();
            assertTrue(ServerModelManager.loadModels(result::set, null));
            var direct = result.get().getModelDefinitions().get("server/direct");
            assertNotNull(direct);
            assertTrue(result.get().getModelDefinitions().get("server/override").isAuth());
            assertFalse(Files.exists(ServerModelManager.FOLDER.resolve("built")));
            long[] hashes = com.elfmcys.yesstevemodel.security.YsmCrypt.calculateModelHashes(
                    direct.getLoadedModelData().getModelHash(), ServerModelManager.serverKey);
            Path cache = ServerModelManager.CACHE_SERVER.resolve("%016x%016x".formatted(hashes[0], hashes[1]));
            try (var payload = com.elfmcys.yesstevemodel.security.YsmCrypt.readInPlace(Files.readAllBytes(cache), ServerModelManager.serverKey)) {
                assertEquals(3, com.elfmcys.yesstevemodel.model.cache.CachedModelReader.read(payload)
                        .mainEntity.animationFiles.get("main").animations.get("animation.test").length);
            }
            var exported = new java.util.concurrent.CountDownLatch(1);
            ServerModelManager.exportModel("server/direct", "direct builtin", value -> exported.countDown());
            assertTrue(exported.await(15, java.util.concurrent.TimeUnit.SECONDS));
            Path output = ServerModelManager.EXPORT.resolve("server/direct.ysm");
            byte[] decrypted = com.elfmcys.yesstevemodel.security.YsmCrypt.decryptYsmFile(Files.readAllBytes(output));
            try (var reader = new com.elfmcys.yesstevemodel.resource.YSMBinaryDeserializer(decrypted)) {
                var raw = reader.deserializeKeepOpen();
                reader.parseYSMFooter(raw);
                assertEquals(direct.getLoadedModelData().getModelHash(), raw.properties.sha256);
                assertEquals("direct builtin", raw.footer.extra);
            }
        }
    }

    private static Path writeModel(String name) throws Exception {
        return writeModel(LocalModelRepository.CUSTOM, name);
    }

    private static Path writeModel(Path root, String name) throws Exception {
        Path folder = Files.createDirectories(root.resolve(name));
        Files.writeString(folder.resolve("ysm.json"), """
                {"metadata":{"name":"Load Fixture"},"files":{"player":{
                  "model":{"main":"main.geo.json"},"texture":["skin.png"],
                  "animation":{"main":"main.animation.json"}}}}
                """);
        Files.writeString(folder.resolve("main.geo.json"), """
                {"format_version":"1.12.0","minecraft:geometry":[{"description":{
                  "identifier":"geometry.test","texture_width":1,"texture_height":1},"bones":[{"name":"root"}]}]}
                """);
        Files.writeString(folder.resolve("main.animation.json"), animation(1));
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), "png", folder.resolve("skin.png").toFile());
        return folder;
    }

    private static String animation(int length) {
        return "{\"animations\":{\"animation.test\":{\"animation_length\":" + length + ",\"bones\":{}}}}";
    }
}
