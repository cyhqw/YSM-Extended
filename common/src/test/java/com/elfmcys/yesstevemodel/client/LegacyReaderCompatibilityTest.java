package com.elfmcys.yesstevemodel.client;

import org.junit.jupiter.api.Test;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Local integration check against the separately compiled, pre-optimization OpenYSMExport reader. */
class LegacyReaderCompatibilityTest {
    // The independent, pre-migration reader retains its own original namespace.
    private static final String LEGACY_CRYPT = "rip.ysm.security.YsmCrypt";

    private static Path siblings() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isDirectory(current.resolve("OpenYSMExport"))) return current;
            current = current.getParent();
        }
        throw new IllegalStateException("Independent legacy reader workspace is unavailable");
    }

    private static Path legacyRun() throws Exception {
        Path runs = siblings().resolve("OpenYSMExport/build/offline-tests");
        try (var children = Files.list(runs)) {
            return children.sorted()
                    .filter(path -> Files.isRegularFile(path.resolve("classes/" + LEGACY_CRYPT.replace('.', '/') + ".class")))
                    .findFirst().orElseThrow();
        }
    }

    private static URLClassLoader legacyReader(Path run) throws Exception {
        return new URLClassLoader(new java.net.URL[]{run.resolve("classes").toUri().toURL(),
                io.netty.buffer.ByteBuf.class.getProtectionDomain().getCodeSource().getLocation(),
                io.netty.util.ByteProcessor.class.getProtectionDomain().getCodeSource().getLocation()},
                ClassLoader.getPlatformClassLoader());
    }

    @Test
    void realFormat15And32ModelsExportThroughTheIndependentLegacyReader() throws Exception {
        Path run = legacyRun();
        try (var legacy = legacyReader(run)) {
            Class<?> crypt = legacy.loadClass(LEGACY_CRYPT);
            Class<?> readerType = legacy.loadClass("com.elfmcys.yesstevemodel.resource.YSMBinaryDeserializer");
            String[] samples = {"real-model-0/config/yes_steve_model/export/BA_下江小春.ysm", "real-model-1/config/yes_steve_model/export/苏沐星.ysm"};
            int[] formats = {15, 32};
            // Use the real-model fixtures archived with the independent reader, not deleted parser installations.
            for (int index = 0; index < samples.length; index++) {
                byte[] file = Files.readAllBytes(run.resolve("artifacts").resolve(samples[index]));
                byte[] oldPlain = (byte[]) crypt.getMethod("decryptYsmFile", byte[].class).invoke(null, (Object) file);
                byte[] plain = YsmCrypt.decryptYsmFile(file);
                assertArrayEquals(oldPlain, plain, "Real input must decode identically");
                int format = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN).getInt();
                assertEquals(formats[index], format, "The archived fixtures must cover both legacy formats");
                byte[] exported;
                try (var payload = new YsmCrypt.CachePayload(Arrays.copyOfRange(plain, 4, plain.length), format)) {
                    exported = LocalModelExporter.encodeFile(payload, "legacy-reader-check");
                }
                byte[] decoded = (byte[]) crypt.getMethod("decryptYsmFile", byte[].class).invoke(null, (Object) exported);
                try (AutoCloseable source = (AutoCloseable) readerType.getConstructor(byte[].class).newInstance((Object) plain);
                     AutoCloseable result = (AutoCloseable) readerType.getConstructor(byte[].class).newInstance((Object) decoded)) {
                    readerType.getMethod("deserializeKeepOpen").invoke(source);
                    Object model = readerType.getMethod("deserializeKeepOpen").invoke(result);
                    Object sourceBuffer = readerType.getMethod("getReader").invoke(source);
                    int coreEnd = ((Number) sourceBuffer.getClass().getMethod("getOffset").invoke(sourceBuffer)).intValue();
                    assertArrayEquals(Arrays.copyOf(plain, coreEnd), Arrays.copyOf(decoded, coreEnd), "Core geometry, textures and animation bytes stay unchanged");
                    readerType.getMethod("parseYSMFooter", model.getClass()).invoke(result, model);
                    Object footer = model.getClass().getField("footer").get(model);
                    assertEquals("legacy-reader-check", footer.getClass().getField("extra").get(footer));
                    Object buffer = readerType.getMethod("getReader").invoke(result);
                    assertEquals(decoded.length, ((Number) buffer.getClass().getMethod("getOffset").invoke(buffer)).intValue(), "Legacy footer must consume the file exactly");
                }
            }
        }
    }

    @Test
    void encryptedPacketsAreReadableInBothDirectionsByTheIndependentLegacyCodec() throws Exception {
        try (var legacy = legacyReader(legacyRun())) {
            Class<?> crypt = legacy.loadClass(LEGACY_CRYPT);
            byte[] key = new byte[56];
            new java.util.Random(265).nextBytes(key);
            byte[] body = new byte[30_720];
            new java.util.Random(1211).nextBytes(body);
            byte[] currentPacket = YsmCrypt.encrypt(body, key, false).data();
            assertArrayEquals(body, (byte[]) crypt.getMethod("decrypt", byte[].class, byte[].class).invoke(null, currentPacket, key));
            Object oldPacket = crypt.getMethod("encrypt", byte[].class, byte[].class, boolean.class).invoke(null, body, key, false);
            byte[] wire = (byte[]) oldPacket.getClass().getMethod("data").invoke(oldPacket);
            assertArrayEquals(body, YsmCrypt.decrypt(wire, key));
            assertArrayEquals(wire, currentPacket, "Wire encryption is byte-for-byte compatible");
        }
    }
}
