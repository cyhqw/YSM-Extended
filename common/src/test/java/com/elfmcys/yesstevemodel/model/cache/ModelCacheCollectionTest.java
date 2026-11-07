package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.security.YsmCrypt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ModelCacheCollectionTest {
    @TempDir Path cache;

    private Path internal() { return cache.resolve("internal/v1"); }
    private ModelCacheStore store() { return new ModelCacheStore(internal()); }

    private Path file(Path path, String content) throws IOException {
        Files.createDirectories(path.getParent());
        return Files.writeString(path, content);
    }

    private Path object(String name) throws IOException {
        return file(internal().resolve("objects/" + name.repeat(64) + ".ymc"), "cached model");
    }

    private void remote(String namespace, String object) throws IOException {
        var index = new RemoteModelIndex(internal(), namespace.repeat(64));
        index.put(UUID.randomUUID(), 32, new RemoteModelIndex.Entry(object.repeat(64), 32, null));
        index.save();
    }

    @Test
    void collectsOrphansButRetainsLocalAndEveryRemoteNamespace() throws Exception {
        Path local = object("a"), firstServer = object("b"), secondServer = object("c"), unused = object("d");
        remote("1", "b");
        remote("2", "c");
        Path unknown = file(internal().resolve("objects/notes.txt"), "not a cache");
        Path serverKey = file(cache.resolve("server_index"), "keep server identity");
        assertEquals(1, store().collectUnused(List.of(new ModelCacheStore.Reference(local, null, null)), cache.resolve("local")));
        assertTrue(Files.exists(local));
        assertTrue(Files.exists(firstServer));
        assertTrue(Files.exists(secondServer));
        assertFalse(Files.exists(unused));
        assertTrue(Files.exists(unknown));
        assertTrue(Files.exists(serverKey));
    }

    @Test
    void removedRemoteEntryDoesNotDeleteAnObjectStillSharedByAnotherServer() throws Exception {
        Path shared = object("a");
        remote("1", "a");
        remote("2", "a");
        var first = new RemoteModelIndex(internal(), "1".repeat(64));
        first.retain(java.util.Map.of());
        first.save();
        assertEquals(0, store().collectUnused(List.of(), cache.resolve("local")));
        var second = new RemoteModelIndex(internal(), "2".repeat(64));
        second.retain(java.util.Map.of());
        second.save();
        assertEquals(1, store().collectUnused(List.of(), cache.resolve("local")));
        assertFalse(Files.exists(shared));
    }

    @Test
    void unindexedWritesAndLazyReferencesSurviveUntilTheNextSession() throws Exception {
        var store = store();
        Path pending;
        try (var payload = new YsmCrypt.CachePayload(new byte[]{1, 2, 3}, 32)) {
            pending = store.write(payload).file();
        }
        Path lazy = object("a");
        store.object("a".repeat(64));
        assertEquals(0, store.collectUnused(List.of(), cache.resolve("local")));
        assertTrue(Files.exists(pending));
        assertTrue(Files.exists(lazy));
        assertEquals(2, store().collectUnused(List.of(), cache.resolve("local")));
    }

    @Test
    void malformedRemoteIndexAbortsBeforeDeletingAnyFile() throws Exception {
        Path unused = object("a");
        file(internal().resolve("remote/" + "1".repeat(64) + "/index.json"), "{broken");
        assertThrows(IOException.class, () -> store().collectUnused(List.of(), cache.resolve("local")));
        assertTrue(Files.exists(unused));
        file(internal().resolve("remote/" + "1".repeat(64) + "/index.json"), "{}");
        assertThrows(IOException.class, () -> store().collectUnused(List.of(), cache.resolve("local")));
        assertTrue(Files.exists(unused));
    }

    @Test
    void legacyLocalCacheAndItsMigrationAreRetainedOnlyWhileReferenced() throws Exception {
        var store = store();
        Path local = file(cache.resolve("local/" + "1".repeat(32)), "legacy");
        Path unused = file(cache.resolve("local/" + "2".repeat(32)), "old legacy");
        var reference = new ModelCacheStore.Reference(local, new byte[56], new UUID(1, 2));
        var migrationFile = ModelCacheStore.class.getDeclaredMethod("migrationFile", ModelCacheStore.Reference.class);
        migrationFile.setAccessible(true);
        Path pointer = file((Path) migrationFile.invoke(store, reference), "a".repeat(64));
        Path migrated = object("a");
        Path orphanPointer = file(internal().resolve("migrations/" + "b".repeat(64) + ".ref"), "c".repeat(64));
        assertEquals(2, store.collectUnused(List.of(reference), cache.resolve("local")));
        assertFalse(Files.exists(unused));
        assertFalse(Files.exists(orphanPointer));
        assertTrue(Files.exists(local));
        assertTrue(Files.exists(pointer));
        assertTrue(Files.exists(migrated));
        assertEquals(3, store.collectUnused(List.of(), cache.resolve("local")));
    }

    @Test
    void confirmedRemoteLegacyCleanupKeepsRetryAndActiveFilesAndStaysInsideCacheRoot() throws Exception {
        var store = store();
        Path directory = cache.resolve("client/server");
        Path obsolete = file(directory.resolve("1".repeat(40)), "obsolete");
        Path retry = file(directory.resolve("2".repeat(40)), "retry");
        Path active = file(directory.resolve("3".repeat(40)), "active");
        Path note = file(directory.resolve("note.txt"), "unknown");
        store.resolve(new ModelCacheStore.Reference(active, new byte[56], null));
        assertEquals(1, store.collectLegacyDirectory(cache, directory, name -> name.equals(retry.getFileName().toString())));
        assertFalse(Files.exists(obsolete));
        assertTrue(Files.exists(retry));
        assertTrue(Files.exists(active));
        assertTrue(Files.exists(note));
        Path boundary = Files.createDirectories(cache.resolve("different-root"));
        assertThrows(IOException.class, () -> store.collectLegacyDirectory(boundary, directory, name -> false));
        assertTrue(Files.exists(retry));
    }
}
