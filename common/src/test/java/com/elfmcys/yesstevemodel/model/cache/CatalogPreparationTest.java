package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class CatalogPreparationTest {
    @TempDir Path root;

    @Test
    void oneInventoryDiscoversModelsArchivesAndPacksWithoutTreatingModelAssetsAsModels() throws Exception {
        Path pack = Files.createDirectories(root.resolve("pack"));
        Files.writeString(pack.resolve("ysm-pack.json"), "{}");
        Path model = Files.createDirectories(pack.resolve("model"));
        Files.writeString(model.resolve("ysm.json"), "{}");
        Path assets = Files.createDirectories(model.resolve("assets"));
        Files.writeString(assets.resolve("ignored.ysm"), "asset");
        Files.writeString(assets.resolve("nested.zip"), "zip");
        Path binary = Files.writeString(pack.resolve("standalone.ysm"), "model");
        var scan = new ModelSourceScanner.SourceScan();
        var inventory = scan.tree(root);
        assertEquals(List.of(model), inventory.modelFolders());
        assertEquals(List.of(binary), inventory.ysmFiles(inventory.modelFolders()));
        assertEquals(List.of(assets.resolve("nested.zip")), inventory.zipFiles());
        assertEquals(List.of(pack), inventory.packDirectories());
        var snapshot = ModelSourceScanner.snapshot(model, null, scan);
        var next = new ModelSourceScanner.SourceScan();
        assertSame(inventory, next.tree(root), "Only validated inventory data is shared between catalogs");
        assertSame(snapshot, ModelSourceScanner.snapshot(model, null, next));
        MessageDigest scanned = ModelSourceScanner.newSha256();
        MessageDigest fresh = ModelSourceScanner.newSha256();
        scan.addState(root, "custom", scanned);
        ModelSourceScanner.addSourceTreeState(root, "custom", fresh);
        assertArrayEquals(scanned.digest(), fresh.digest());
    }

    @Test
    void explicitRefreshInvalidatesPreviouslySelectedSubtreeEvenWithPreservedAttributes() throws Exception {
        Path model = Files.createDirectories(root.resolve("selected"));
        Path file = Files.writeString(model.resolve("ysm.json"), "one");
        var old = ModelSourceScanner.snapshot(model, null, new ConcurrentHashMap<>());
        var modified = Files.getLastModifiedTime(file);
        Files.writeString(file, "two");
        Files.setLastModifiedTime(file, modified);
        var forced = new ModelSourceScanner.SourceScan(root);
        forced.tree(root);
        var changed = ModelSourceScanner.snapshot(model, old, forced);
        assertNotEquals(old.fingerprint, changed.fingerprint);
        var selected = ModelSourceScanner.snapshot(model, changed, new ConcurrentHashMap<>());
        assertEquals(changed.fingerprint, selected.fingerprint);
    }

    @Test
    void switchingSourceRootsDoesNotReuseHashesFromMatchingFileAttributes() throws Exception {
        Path first = Files.createDirectories(root.resolve("first"));
        Path second = Files.createDirectories(root.resolve("second"));
        Path firstFile = Files.writeString(first.resolve("ysm.json"), "one");
        Path secondFile = Files.writeString(second.resolve("ysm.json"), "two");
        Files.setLastModifiedTime(secondFile, Files.getLastModifiedTime(firstFile));
        var previous = ModelSourceScanner.snapshot(first, null, new ModelSourceScanner.SourceScan());
        var changed = ModelSourceScanner.snapshot(second, previous, new ModelSourceScanner.SourceScan());
        assertNotEquals(previous.fingerprint, changed.fingerprint);
    }

    @Test
    void blacklistFiltersBuiltinModelsWithoutExtractingFiles() throws Exception {
        Path source = Files.createDirectories(root.resolve("source"));
        Path allowed = Files.createDirectories(source.resolve("group/allowed"));
        Path blocked = Files.createDirectories(source.resolve("group/blocked"));
        Path fallback = Files.createDirectories(source.resolve("default"));
        Files.writeString(allowed.resolve("ysm.json"), "allowed");
        Files.writeString(blocked.resolve("ysm.json"), "blocked");
        Files.writeString(fallback.resolve("ysm.json"), "default");
        Path blacklist = root.resolve("blacklist.txt");
        var all = BuiltinModelSource.open(source, blacklist, false);
        assertEquals(3, all.modelFolders().size());
        Files.writeString(blacklist, "group/blocked/\n");
        var filtered = BuiltinModelSource.open(source, blacklist, false);
        assertTrue(filtered.modelFolders().contains(allowed));
        assertFalse(filtered.modelFolders().contains(blocked));
        assertThrows(java.nio.file.NoSuchFileException.class, () -> filtered.snapshot(blocked, null));
        Files.writeString(blacklist, ".*\n");
        assertEquals(List.of(fallback), BuiltinModelSource.open(source, blacklist, false).modelFolders());
        assertFalse(Files.exists(root.resolve("built")));
    }

    @Test
    void retiresOnlyIdenticalExtractedFilesAndPreservesUserEdits() throws Exception {
        Path source = Files.createDirectories(root.resolve("resources/group/model"));
        Files.writeString(source.resolve("ysm.json"), "original");
        Files.writeString(source.resolve("animation.json"), "original animation");
        Path extracted = Files.createDirectories(root.resolve("config/built/group/model"));
        Files.copy(source.resolve("ysm.json"), extracted.resolve("ysm.json"));
        Files.writeString(extracted.resolve("animation.json"), "edited animation");
        Files.writeString(extracted.resolve("personal.txt"), "user file");
        BuiltinModelSource.retireExtractedCopy(root.resolve("config"), root.resolve("resources"));
        assertFalse(Files.exists(extracted.resolve("ysm.json")));
        assertEquals("edited animation", Files.readString(extracted.resolve("animation.json")));
        assertEquals("user file", Files.readString(extracted.resolve("personal.txt")));
        assertEquals("original", Files.readString(source.resolve("ysm.json")));
    }

    @Test
    void removesTheRetiredDirectoryWhenAllFilesAreUnmodified() throws Exception {
        Path source = Files.createDirectories(root.resolve("resources/group/model"));
        Files.writeString(source.resolve("ysm.json"), "original");
        Path extracted = Files.createDirectories(root.resolve("config/built/group/model"));
        Files.copy(source.resolve("ysm.json"), extracted.resolve("ysm.json"));
        BuiltinModelSource.retireExtractedCopy(root.resolve("config"), root.resolve("resources"));
        assertFalse(Files.exists(root.resolve("config/built")));
    }

    @Test
    void parsedHandoffIsRequestedBoundedContentMatchedAndOneShot() {
        var handoff = new ParsedModelHandoff(100);
        var cache = new ModelCacheStore.Reference(root.resolve("model.ymc"), null, null);
        var other = new ModelCacheStore.Reference(root.resolve("other.ymc"), null, null);
        var model = new RawYsmModel();
        handoff.request("selected");
        handoff.offer("other", cache, model, 10);
        assertNull(handoff.take("other", cache));
        handoff.offer("selected", cache, model, 10);
        assertNull(handoff.take("selected", other));
        handoff.request("selected");
        handoff.offer("selected", cache, model, 10);
        var prepared = handoff.take("selected", cache);
        assertNotNull(prepared);
        assertSame(model.mainEntity, prepared.mainEntity);
        assertEquals(32, prepared.formatVersion);
        assertEquals(0, prepared.footer.unkInt1);
        assertNull(handoff.take("selected", cache));
        handoff.request("selected");
        handoff.offer("selected", cache, model, 26);
        assertNull(handoff.take("selected", cache));
    }

    @Test
    void handoffFallsBackWhenBinaryNormalizationChangesTextureOrAnimationSelection() {
        var handoff = new ParsedModelHandoff(100);
        var cache = new ModelCacheStore.Reference(root.resolve("model.ymc"), null, null);
        var raw = new RawYsmModel();
        var sub = new RawYsmModel.RawSubEntity();
        sub.textures.put("first", new RawYsmModel.RawTexture());
        sub.textures.put("second", new RawYsmModel.RawTexture());
        raw.projectiles.add(sub);
        handoff.request("selected");
        handoff.offer("selected", cache, raw, 10);
        assertNull(handoff.take("selected", cache));
        raw.projectiles.clear();
        var animation = new RawYsmModel.RawAnimationFile();
        animation.animType = 1;
        raw.mainEntity.animationFiles.put("custom_name", animation);
        handoff.request("selected");
        handoff.offer("selected", cache, raw, 10);
        assertNull(handoff.take("selected", cache));
    }
}
