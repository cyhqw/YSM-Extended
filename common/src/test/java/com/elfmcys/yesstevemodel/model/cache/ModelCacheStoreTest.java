package com.elfmcys.yesstevemodel.model.cache;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ModelCacheStoreTest {
    @TempDir Path directory;

    @Test
    void internalRgbaCacheAvoidsTranscodingWithoutChangingThePublicFormat() throws Exception {
        var raw = new com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel();
        raw.mainEntity.mainModel = new com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel.RawGeometry();
        raw.mainEntity.mainModel.modelType = 1;
        raw.mainEntity.mainModel.visibleBoundsOffset = new float[3];
        var texture = new com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel.RawTexture();
        texture.name = "skin";
        texture.hash = "fixture";
        texture.width = texture.height = 1;
        texture.imageFormat = -1;
        texture.data = new byte[]{17, 31, 63, (byte) 128};
        raw.mainEntity.textures.put(texture.name, texture);
        for (boolean internal : new boolean[]{true, false}) {
            try (var bytes = internal ? com.elfmcys.yesstevemodel.resource.YSMBinarySerializer.serializeCache(raw)
                    : com.elfmcys.yesstevemodel.resource.YSMBinarySerializer.serialize(raw, 32, true);
                 var payload = new YsmCrypt.CachePayload(bytes.toArray(), 32)) {
                var restored = CachedModelReader.read(payload).mainEntity.textures.get("skin");
                assertEquals(internal ? -1 : 2, restored.imageFormat);
                if (internal) assertArrayEquals(texture.data, restored.data);
                else assertArrayEquals(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, java.util.Arrays.copyOf(restored.data, 4));
            }
        }
    }

    @Test
    void contentAndCodecIdentifyObjectsAndLegacyReadsMigrateWithoutDeletingTheSource() throws Exception {
        ModelCacheStore store = new ModelCacheStore(directory.resolve("internal"));
        byte[] raw = "same author hash, actual model bytes".getBytes(StandardCharsets.UTF_8);
        ModelCacheStore.Reference original;
        try (var payload = new YsmCrypt.CachePayload(raw, 32)) {
            original = store.write(payload);
            assertEquals(original, store.write(payload));
        }
        try (var payload = new YsmCrypt.CachePayload(raw, 31)) {
            assertNotEquals(original, store.write(payload), "Codec format is part of the content identity");
        }
        try (var payload = new YsmCrypt.CachePayload("changed model".getBytes(StandardCharsets.UTF_8), 32)) {
            assertNotEquals(original, store.write(payload), "Identity comes from bytes, not model metadata");
        }
        try (var decoded = store.read(original)) {
            assertEquals(32, decoded.formatVersion());
            assertArrayEquals(raw, decoded.data());
        }
        ModelCacheStore.Reference wrongName = store.object("0".repeat(64));
        Files.copy(original.file(), wrongName.file());
        assertThrows(IOException.class, () -> store.read(wrongName));

        byte[] key = new byte[56];
        UUID hash = new UUID(17, 29);
        Path legacyFile = directory.resolve("legacy-cache");
        byte[] encrypted = YsmCrypt.encryptServerCache(raw, key, hash.getMostSignificantBits(), hash.getLeastSignificantBits());
        Files.write(legacyFile, encrypted);
        var legacy = new ModelCacheStore.Reference(legacyFile, key, hash);
        try (var decoded = store.read(legacy)) {
            assertArrayEquals(raw, decoded.data());
        }
        assertEquals(original, store.resolve(legacy));
        assertArrayEquals(encrypted, Files.readAllBytes(legacyFile), "Migration preserves the usable legacy source");
        assertEquals(0, DecompressionBudget.shared().reservedBytes());
    }

    @Test
    void corruptedContainerHeaderIsRejectedBeforeTheSingleDownloadRequestAndFreshDataRepairsIt() throws Exception {
        ModelCacheStore store = new ModelCacheStore(directory);
        byte[] raw = "cache header integrity".getBytes(StandardCharsets.UTF_8);
        try (var payload = new YsmCrypt.CachePayload(raw, 32)) {
            var source = store.write(payload);
            byte[] bytes = Files.readAllBytes(source.file());
            assertEquals(2, ByteBuffer.wrap(bytes).getInt(8));
            // Alter only the declared raw size, keeping it valid and within the memory limit.
            ByteBuffer.wrap(bytes).putLong(16, raw.length + 1L);
            Files.write(source.file(), bytes);
            assertThrows(IOException.class, () -> store.verify(source));
            assertEquals(source, store.write(payload));
            assertEquals(32, store.verify(source));
            try (var decoded = store.read(source)) {
                assertArrayEquals(raw, decoded.data());
            }
        }
        assertEquals(0, DecompressionBudget.shared().reservedBytes());
    }
}
