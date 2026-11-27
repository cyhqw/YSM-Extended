package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Optional derived data: source payloads remain the authority and the public format is unchanged. */
public final class ModelBakeCache {
    private static final int MAGIC = 0x59534d42;
    private static final int VERSION = 3; // Rebuild visibility derived from the former VP8L palette-padding bug.
    private static final int MAX_BYTES = 64 * 1024 * 1024;

    private ModelBakeCache() {}

    public static Session open(Path root, String revision) {
        Path file = revision == null ? null : root.resolve("baked").resolve(
                ModelCacheStore.digest(revision.getBytes(StandardCharsets.UTF_8)) + ".bake");
        return new Session(file);
    }

    public static final class Geometry {
        public final int[] boneCubes;
        public final int[] cubeFaces;
        public final int[] parents;
        public final int[] partMasks;
        public final byte[] faces;
        public final byte[] culled;
        public final boolean[] translucent;

        public Geometry(RawYsmModel.RawGeometry raw, int textureCount) {
            this(boneCounts(raw), faceCounts(raw), textureCount);
        }

        /** Native input uses the existing on-disk layout without rebuilding face objects. */
        public Geometry(int[] boneCubeCounts, int[] cubeFaceCounts, int textureCount) {
            boneCubes = boneCubeCounts.clone();
            cubeFaces = cubeFaceCounts.clone();
            parents = new int[boneCubes.length];
            partMasks = new int[boneCubes.length];
            int cubes = 0, faceCount = 0;
            for (int count : boneCubes) {
                if (count < 0) throw new IllegalArgumentException("Negative cube count");
                cubes = Math.addExact(cubes, count);
            }
            if (cubes != cubeFaces.length) throw new IllegalArgumentException("Invalid cube layout");
            for (int count : cubeFaces) {
                if (count < 0) throw new IllegalArgumentException("Negative face count");
                faceCount = Math.addExact(faceCount, count);
            }
            faces = new byte[faceCount];
            culled = new byte[cubes];
            translucent = new boolean[Math.max(1, textureCount)];
        }

        private static int[] boneCounts(RawYsmModel.RawGeometry raw) {
            return raw.boneCubeCounts != null ? raw.boneCubeCounts : raw.bones.stream().mapToInt(bone -> bone.cubes.size()).toArray();
        }

        private static int[] faceCounts(RawYsmModel.RawGeometry raw) {
            return raw.cubeFaceCounts != null ? raw.cubeFaceCounts
                    : raw.bones.stream().flatMap(bone -> bone.cubes.stream()).mapToInt(RawYsmModel.RawCube::faceCount).toArray();
        }

        private Geometry(DataInputStream input) throws IOException {
            boneCubes = readInts(input);
            cubeFaces = readInts(input);
            parents = readInts(input);
            partMasks = readInts(input);
            faces = readBytes(input);
            culled = readBytes(input);
            byte[] flags = readBytes(input);
            translucent = new boolean[flags.length];
            for (int i = 0; i < flags.length; i++) translucent[i] = flags[i] != 0;
        }

        public boolean matches(RawYsmModel.RawGeometry raw, int textures) {
            if (raw != null && raw.boneCubeCounts != null && raw.cubeFaceCounts != null) {
                return matches(raw.boneCubeCounts, raw.cubeFaceCounts, textures);
            }
            if (raw == null || boneCubes.length != raw.bones.size() || parents.length != boneCubes.length
                    || partMasks.length != boneCubes.length || translucent.length != Math.max(1, textures)
                    || culled.length != cubeFaces.length) return false;
            int cubeIndex = 0, faceCount = 0;
            for (int i = 0; i < boneCubes.length; i++) {
                if (parents[i] < -1 || parents[i] >= boneCubes.length || partMasks[i] < 0 || partMasks[i] > 3) return false;
                var bone = raw.bones.get(i);
                if (bone.cubes.size() != boneCubes[i]) return false;
                for (var cube : bone.cubes) {
                    if (cubeIndex >= cubeFaces.length || cube.faceCount() != cubeFaces[cubeIndex++]) return false;
                    faceCount += cube.faceCount();
                }
            }
            return cubeIndex == cubeFaces.length && faceCount == faces.length;
        }

        public boolean matches(int[] boneCubeCounts, int[] cubeFaceCounts, int textures) {
            if (!Arrays.equals(boneCubes, boneCubeCounts) || !Arrays.equals(cubeFaces, cubeFaceCounts)
                    || parents.length != boneCubes.length || partMasks.length != boneCubes.length
                    || translucent.length != Math.max(1, textures) || culled.length != cubeFaces.length) return false;
            for (int i = 0; i < parents.length; i++) {
                if (parents[i] < -1 || parents[i] >= parents.length || partMasks[i] < 0 || partMasks[i] > 3) return false;
            }
            long count = 0;
            for (int value : cubeFaces) count += value;
            return count == faces.length;
        }

        private void write(DataOutputStream output) throws IOException {
            writeInts(output, boneCubes);
            writeInts(output, cubeFaces);
            writeInts(output, parents);
            writeInts(output, partMasks);
            writeBytes(output, faces);
            writeBytes(output, culled);
            output.writeInt(translucent.length);
            for (boolean flag : translucent) output.writeBoolean(flag);
        }
    }

    public static final class Session implements AutoCloseable {
        private final Path file;
        private final Map<String, Geometry> geometries = new LinkedHashMap<>();
        private boolean changed;
        private int hits;

        private Session(Path file) {
            this.file = file;
            if (file == null || !Files.isRegularFile(file)) return;
            try {
                if (Files.size(file) > MAX_BYTES) return;
                byte[] bytes = Files.readAllBytes(file);
                if (bytes.length < 40) return;
                byte[] checksum = ModelSourceScanner.newSha256().digest(Arrays.copyOfRange(bytes, 32, bytes.length));
                if (!MessageDigest.isEqual(checksum, Arrays.copyOf(bytes, 32))) return;
                try (var input = new DataInputStream(new ByteArrayInputStream(bytes, 32, bytes.length - 32))) {
                    if (input.readInt() != MAGIC || input.readInt() != VERSION) return;
                    int count = readCount(input, 1);
                    for (int i = 0; i < count; i++) geometries.put(input.readUTF(), new Geometry(input));
                    if (input.available() != 0) geometries.clear();
                }
            } catch (IOException | RuntimeException error) {
                geometries.clear();
                YesSteveModel.LOGGER.debug("[YSM Load] Rebuilding derived geometry cache: {}", file, error);
            }
        }

        public Geometry get(String name, RawYsmModel.RawGeometry raw, int textures) {
            Geometry value = geometries.get(name);
            if (value == null || !value.matches(raw, textures)) return null;
            hits++;
            return value;
        }

        public void put(String name, Geometry geometry) {
            geometries.put(name, geometry);
            changed = true;
        }

        public int hits() { return hits; }

        @Override
        public void close() {
            if (!changed || file == null) return;
            try {
                var bytes = new ByteArrayOutputStream();
                try (var output = new DataOutputStream(bytes)) {
                    output.writeInt(MAGIC);
                    output.writeInt(VERSION);
                    output.writeInt(geometries.size());
                    for (var entry : geometries.entrySet()) {
                        output.writeUTF(entry.getKey());
                        entry.getValue().write(output);
                    }
                }
                byte[] payload = bytes.toByteArray();
                if (payload.length <= MAX_BYTES - 32) {
                    ModelCacheStore.writeAtomic(file, ModelSourceScanner.newSha256().digest(payload), payload);
                }
            } catch (IOException | RuntimeException error) {
                YesSteveModel.LOGGER.debug("[YSM Load] Could not persist derived geometry cache: {}", file, error);
            }
        }
    }

    private static int readCount(DataInputStream input, int width) throws IOException {
        int count = input.readInt();
        if (count < 0 || count > input.available() / width) throw new IOException("Invalid derived geometry length");
        return count;
    }

    private static int[] readInts(DataInputStream input) throws IOException {
        int[] result = new int[readCount(input, Integer.BYTES)];
        for (int i = 0; i < result.length; i++) result[i] = input.readInt();
        return result;
    }

    private static byte[] readBytes(DataInputStream input) throws IOException {
        return input.readNBytes(readCount(input, 1));
    }

    private static void writeInts(DataOutputStream output, int[] values) throws IOException {
        output.writeInt(values.length);
        for (int value : values) output.writeInt(value);
    }

    private static void writeBytes(DataOutputStream output, byte[] values) throws IOException {
        output.writeInt(values.length);
        output.write(values);
    }
}
