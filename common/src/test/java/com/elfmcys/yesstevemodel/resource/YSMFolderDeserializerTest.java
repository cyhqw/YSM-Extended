package com.elfmcys.yesstevemodel.resource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class YSMFolderDeserializerTest {
    @TempDir Path directory;

    @Test
    void globalScanReadsReferencedFilesOnceAndPreservesTheCompleteFolderHash() throws Exception {
        Map<String, byte[]> files = new TreeMap<>();
        files.put("ysm.json", bytes("{}"));
        files.put("unused.bin", new byte[]{1, 2, 3, 4});
        files.put("sounds/voice.ogg", new byte[]{5, 6, 7, 8});
        files.put("lang/en_us.json", bytes("{\"metadata.name\":\"fixture\"}"));
        files.put("functions/test.molang", bytes("return 1;"));
        for (var entry : files.entrySet()) {
            Path path = directory.resolve(entry.getKey());
            Files.createDirectories(path.getParent());
            Files.write(path, entry.getValue());
        }

        try (var io = mockStatic(Files.class, CALLS_REAL_METHODS);
             var reader = new YSMFolderDeserializer(directory)) {
            var model = reader.deserialize();
            assertEquals(folderHash(files), model.properties.sha256);
            assertArrayEquals(files.get("sounds/voice.ogg"), model.soundFiles.get("voice").data);
            assertEquals("fixture", model.languageFiles.get("en_us").data.get("metadata.name"));
            assertArrayEquals(files.get("functions/test.molang"), model.functionFiles.get("test").data);
            io.verify(() -> Files.readAllBytes(directory.resolve("ysm.json")), times(1));
            io.verify(() -> Files.readAllBytes(directory.resolve("unused.bin")), never());
            io.verify(() -> Files.newInputStream(directory.resolve("unused.bin")), times(1));
        }
    }

    @Test
    void bmpAndJpegDimensionsDoNotDecodePixelImages() throws Exception {
        for (String format : new String[]{"bmp", "jpeg"}) {
            ByteArrayOutputStream encoded = new ByteArrayOutputStream();
            assertTrue(ImageIO.write(new BufferedImage(3, 5, BufferedImage.TYPE_INT_RGB), format, encoded));
            Map<String, byte[]> files = new LinkedHashMap<>();
            files.put("ysm.json", bytes("{\"files\":{\"player\":{\"texture\":[\"skin." + format + "\"]}}}"));
            files.put("skin." + format, encoded.toByteArray());
            try (var images = mockStatic(ImageIO.class, CALLS_REAL_METHODS);
                 var reader = new YSMFolderDeserializer(files)) {
                var texture = reader.deserialize().mainEntity.textures.get("skin");
                assertEquals(3, texture.width);
                assertEquals(5, texture.height);
                images.verify(() -> ImageIO.read(any(InputStream.class)), never());
            }
        }
    }

    private static String folderHash(Map<String, byte[]> files) throws Exception {
        MessageDigest aggregate = MessageDigest.getInstance("MD5");
        for (var entry : files.entrySet()) {
            aggregate.update(bytes(entry.getKey()));
            aggregate.update(bytes(HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(entry.getValue()))));
        }
        return HexFormat.of().formatHex(aggregate.digest());
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
