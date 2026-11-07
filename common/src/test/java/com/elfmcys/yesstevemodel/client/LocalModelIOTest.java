package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.resource.YSMBinaryDeserializer;
import com.elfmcys.yesstevemodel.resource.YSMBinarySerializer;
import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LocalModelIOTest {
    @TempDir
    Path customModel;

    @Test
    void rereadingAnEditedCustomAnimationChangesItsCacheIdentityEvenWithPreservedTimestamp() throws Exception {
        writeModel(1.0f);
        Path animation = customModel.resolve("main.animation.json");
        var originalTime = Files.getLastModifiedTime(animation);
        long originalLength = Files.size(animation);
        RawYsmModel first = readModel();

        writeAnimation(2.0f);
        assertEquals(originalLength, Files.size(animation));
        Files.setLastModifiedTime(animation, originalTime);
        RawYsmModel changed = readModel();

        assertNotEquals(first.properties.sha256, changed.properties.sha256);
        assertEquals(1.0f, first.mainEntity.animationFiles.get("main").animations.get("animation.reload").length);
        assertEquals(2.0f, changed.mainEntity.animationFiles.get("main").animations.get("animation.reload").length);
        byte[] key = new byte[56];
        assertFalse(java.util.Arrays.equals(YsmCrypt.calculateModelHashes(first.properties.sha256, key),
                YsmCrypt.calculateModelHashes(changed.properties.sha256, key)), "The modified file must resolve to a new cache entry");
    }

    @Test
    void deletingAnAnimationFileDoesNotReuseItsOldParsedContents() throws Exception {
        writeModel(1.0f);
        RawYsmModel first = readModel();
        Files.delete(customModel.resolve("main.animation.json"));

        RawYsmModel changed = readModel();

        assertTrue(changed.mainEntity.animationFiles.isEmpty());
        assertNotEquals(first.properties.sha256, changed.properties.sha256);
    }

    @Test
    void corruptCustomJsonFailsInsteadOfReturningThePreviouslyLoadedModel() throws Exception {
        writeModel(1.0f);
        assertEquals("Reload Fixture", readModel().metadata.name);
        Files.writeString(customModel.resolve("ysm.json"), "{broken json");
        assertThrows(RuntimeException.class, this::readModel);
    }

    @Test
    void localCacheExportCanBeDecryptedAndImportedWithItsAnimationAndFooterIntact() throws Exception {
        writeModel(2.0f);
        RawYsmModel source = readModel();
        byte[] serialized;
        try (var buffer = YSMBinarySerializer.serialize(source, 32, true)) {
            serialized = buffer.toArray();
        }
        byte[] exported;
        try (var payload = new YsmCrypt.CachePayload(serialized, 32)) {
            exported = LocalModelExporter.encodeFile(payload, "round-trip export");
        }
        byte[] decrypted = YsmCrypt.decryptYsmFile(exported);
        try (YSMBinaryDeserializer reader = new YSMBinaryDeserializer(decrypted)) {
            RawYsmModel imported = reader.deserializeKeepOpen();
            reader.parseYSMFooter(imported);
            assertEquals(source.metadata.name, imported.metadata.name);
            assertEquals(source.properties.sha256, imported.properties.sha256);
            assertEquals(2.0f, imported.mainEntity.animationFiles.get("main").animations.get("animation.reload").length);
            assertEquals("round-trip export", imported.footer.extra);
            assertEquals(32, imported.footer.version);
        }
    }

    @Test
    void corruptCacheCannotProduceAnExportFile() {
        assertThrows(Exception.class, () -> {
            try (var payload = new YsmCrypt.CachePayload(new byte[]{1, 2, 3}, 32)) {
                LocalModelExporter.encodeFile(payload, null);
            }
        });
    }

    private void writeModel(float animationLength) throws Exception {
        Files.writeString(customModel.resolve("ysm.json"), """
                {"metadata":{"name":"Reload Fixture"},"files":{"player":{"animation":{"main":"main.animation.json"}}}}
                """);
        writeAnimation(animationLength);
    }

    private void writeAnimation(float animationLength) throws Exception {
        Files.writeString(customModel.resolve("main.animation.json"),
                "{\"animations\":{\"animation.reload\":{\"animation_length\":" + animationLength + ",\"bones\":{}}}}");
    }

    private RawYsmModel readModel() throws Exception {
        try (YSMFolderDeserializer reader = new YSMFolderDeserializer(customModel)) {
            return reader.deserialize();
        }
    }
}
