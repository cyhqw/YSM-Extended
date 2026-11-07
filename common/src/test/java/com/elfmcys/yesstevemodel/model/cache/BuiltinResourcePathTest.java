package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class BuiltinResourcePathTest {
    @TempDir Path temporary;

    @Test
    void packedSnapshotsAreSharedButSameSizedRebuiltJarsDoNotReuseOldHashes() throws Exception {
        Path archive = temporary.resolve("models.jar");
        writeArchive(archive, "one");
        ModelSourceScanner.SourceSnapshot previous;
        try (var jar = FileSystems.newFileSystem(archive, Map.of())) {
            Path root = jar.getPath("/builtin");
            var source = BuiltinModelSource.open(root, temporary.resolve("blacklist"), false);
            previous = source.snapshot(root.resolve("group/model"), null);
            var warm = BuiltinModelSource.open(root, temporary.resolve("blacklist"), false);
            assertSame(source.scan(), warm.scan());
            assertSame(previous, warm.snapshot(root.resolve("group/model"), previous));
            assertTrue(previous.path.startsWith("jar:"));
            assertTrue(jar.isOpen());
        }
        writeArchive(archive, "two");
        try (var jar = FileSystems.newFileSystem(archive, Map.of())) {
            Path root = jar.getPath("/builtin");
            var source = BuiltinModelSource.open(root, temporary.resolve("blacklist"), false);
            var changed = source.snapshot(root.resolve("group/model"), previous);
            assertEquals(previous.files.get("ysm.json").size, changed.files.get("ysm.json").size);
            assertEquals(previous.files.get("ysm.json").modified, changed.files.get("ysm.json").modified);
            assertNotEquals(previous.fingerprint, changed.fingerprint);
        }
    }

    private static void writeArchive(Path archive, String value) throws Exception {
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            var entry = new ZipEntry("builtin/group/model/ysm.json");
            entry.setTime(0);
            zip.putNextEntry(entry);
            zip.write(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    @Test
    void everyBundledModelParsesIdenticallyFromADirectoryAndAJarPath() throws Exception {
        String prefix = "assets/yes_steve_model/builtin";
        Path source = Path.of(Objects.requireNonNull(getClass().getResource("/" + prefix)).toURI());
        Path archive = temporary.resolve("builtin-resources.jar");
        try (var files = Files.walk(source); var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new ZipEntry(prefix + '/' + source.relativize(file).toString().replace('\\', '/')));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
        int models = 0;
        Gson gson = new GsonBuilder().serializeSpecialFloatingPointValues().create();
        try (var jar = FileSystems.newFileSystem(archive, Map.of()); var files = Files.walk(source)) {
            for (Path config : files.filter(file -> file.getFileName().toString().equals("ysm.json")).toList()) {
                Path directory = config.getParent();
                String id = source.relativize(directory).toString().replace('\\', '/');
                try (var diskReader = new YSMFolderDeserializer(directory);
                     var jarReader = new YSMFolderDeserializer(jar.getPath('/' + prefix + '/' + id))) {
                    var diskModel = diskReader.deserialize();
                    var jarModel = jarReader.deserialize();
                    assertEquals(diskModel.properties.sha256, jarModel.properties.sha256, id);
                    assertEquals(gson.toJsonTree(diskModel), gson.toJsonTree(jarModel), id);
                    models++;
                }
            }
        }
        assertTrue(models > 0);
        assertFalse(Files.exists(temporary.resolve("built")));
        System.out.println("Builtin directory/JAR deserialization parity: " + models + " models");
    }
}
