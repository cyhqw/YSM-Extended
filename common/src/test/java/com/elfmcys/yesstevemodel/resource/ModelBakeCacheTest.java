package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.model.cache.ModelBakeCache;
import com.elfmcys.yesstevemodel.resource.models.GeometryDescription;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ModelBakeCacheTest {
    @TempDir Path directory;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cachedReplayPreservesFacesCullingAndBoneRoutingWithoutAlphaWork(boolean allCutout) throws Exception {
        var raw = geometry();
        var derived = new ModelBakeCache.Geometry(raw, 2);
        GeoModel cold = bake(raw, scanner(), allCutout, null, derived);
        assertArrayEquals(new int[]{-1, 0, -1, -1}, derived.parents);
        assertArrayEquals(new int[]{1, 1, 2, 3}, derived.partMasks);
        var cubes = cold.bakedBones.get(1).cubes;
        assertEquals(2, cubes.size(), "The fully invisible cube is omitted");
        assertTrue(cubes.get(0).cullable, "An inverted shell stays culled after invisible-face filtering");
        assertEquals(allCutout, cubes.get(1).cullable, "The adjacent plane follows only its own culling route");
        assertTrue(cubes.get(0).quads.getFirst().isTranslucent);
        try (var cache = ModelBakeCache.open(directory, "fixture")) {
            assertNull(cache.get("main", raw, 2));
            cache.put("main", derived);
        }

        var noScanning = new YSMClientMapper.TranslucencyScanner(new BufferedImage[0], 2) {
            @Override public int scan(RawYsmModel.RawFace face) {
                throw new AssertionError("A warm derived cache must not rescan texture alpha");
            }
        };
        try (var cache = ModelBakeCache.open(directory, "fixture")) {
            var restored = cache.get("main", raw, 2);
            assertNotNull(restored);
            assertEquals(1, cache.hits());
            assertArrayEquals(derived.faces, restored.faces);
            assertArrayEquals(derived.culled, restored.culled);
            assertSameMesh(cold, bake(raw, noScanning, allCutout, restored, null), 2);
        }
    }

    @Test
    void changedTopologyRevisionChecksumAndVersionBecomeCacheMissesAndRebuildNormally() throws Exception {
        var raw = geometry();
        var derived = new ModelBakeCache.Geometry(raw, 2);
        GeoModel expected = bake(raw, scanner(), false, null, derived);
        try (var cache = ModelBakeCache.open(directory, "fixture")) {
            cache.put("main", derived);
        }
        try (var cache = ModelBakeCache.open(directory, "fixture")) {
            assertNull(cache.get("main", raw, 1), "Texture-set changes cannot reuse alpha classification");
            var changed = geometry();
            changed.bones.get(1).cubes.getFirst().faces.removeLast();
            assertNull(cache.get("main", changed, 2));
            changed = geometry();
            changed.bones.get(0).cubes.add(changed.bones.get(1).cubes.removeLast());
            assertNull(cache.get("main", changed, 2), "Equal total counts do not hide a changed bone/cube layout");
        }
        try (var cache = ModelBakeCache.open(directory, "new-source-revision")) {
            assertNull(cache.get("main", raw, 2));
        }

        Path file;
        try (var files = Files.list(directory.resolve("baked"))) {
            file = files.findFirst().orElseThrow();
        }
        byte[] intact = Files.readAllBytes(file);
        byte[] brokenChecksum = intact.clone();
        brokenChecksum[brokenChecksum.length - 1] ^= 1;
        byte[] newerVersion = intact.clone();
        ByteBuffer.wrap(newerVersion).putInt(36, Integer.MAX_VALUE);
        byte[] checksum = MessageDigest.getInstance("SHA-256")
                .digest(Arrays.copyOfRange(newerVersion, 32, newerVersion.length));
        System.arraycopy(checksum, 0, newerVersion, 0, checksum.length);

        for (byte[] invalid : List.of(brokenChecksum, newerVersion)) {
            Files.write(file, invalid);
            try (var cache = ModelBakeCache.open(directory, "fixture")) {
                assertNull(cache.get("main", raw, 2));
                assertEquals(0, cache.hits());
                var rebuilt = new ModelBakeCache.Geometry(raw, 2);
                assertSameMesh(expected, bake(raw, scanner(), false, null, rebuilt), 2);
                cache.put("main", rebuilt);
            }
            try (var cache = ModelBakeCache.open(directory, "fixture")) {
                assertNotNull(cache.get("main", raw, 2), "A miss replaces derived data without breaking the source model");
            }
        }
    }

    @Test
    void nativeAlphaAndBufferedImagesMatchForMultipleTexturesUniformFastPathsAndRepeatedUvs() {
        BufferedImage[] images = {image(17, 11, -1), image(9, 19, -1), null};
        OuterFileTexture.AlphaData[] alpha = {alpha(images[0]), alpha(images[1]), null};
        var buffered = new YSMClientMapper.TranslucencyScanner(images, 3);
        var nativeAlpha = new YSMClientMapper.TranslucencyScanner(alpha, 3);
        var faces = new ArrayList<RawYsmModel.RawFace>();
        faces.add(rectangle(0, 0, 1, 1));
        faces.add(rectangle(0.5f, 0.5f, 0.5f, 0.5f));
        faces.add(rectangle(-1, -1, 2, 2));
        Random random = new Random(281);
        for (int i = 0; i < 96; i++) {
            faces.add(rectangle(random.nextFloat() * 1.5f - 0.25f, random.nextFloat() * 1.5f - 0.25f,
                    random.nextFloat() * 1.5f - 0.25f, random.nextFloat() * 1.5f - 0.25f));
        }
        for (int repetition = 0; repetition < 2; repetition++) {
            for (var face : faces) {
                int expected = bruteAlpha(images, face);
                assertEquals(expected, buffered.scan(face));
                assertEquals(expected, nativeAlpha.scan(face));
                assertArrayEquals(buffered.getResults(), nativeAlpha.getResults());
            }
        }
        var bufferedArm = buffered.fork(3);
        var nativeArm = nativeAlpha.fork(3);
        for (var face : faces.reversed()) {
            assertEquals(bufferedArm.scan(face), nativeArm.scan(face));
            assertArrayEquals(bufferedArm.getResults(), nativeArm.getResults());
        }
        for (int value : new int[]{0, 128, 255}) {
            BufferedImage uniform = image(16, 16, value);
            var scanner = new YSMClientMapper.TranslucencyScanner(new OuterFileTexture.AlphaData[]{alpha(uniform)}, 1);
            for (var face : faces) assertEquals(bruteAlpha(new BufferedImage[]{uniform}, face), scanner.scan(face));
        }
    }

    private static GeoModel bake(RawYsmModel.RawGeometry raw, YSMClientMapper.TranslucencyScanner scanner,
                                 boolean allCutout, ModelBakeCache.Geometry previous, ModelBakeCache.Geometry next) throws Exception {
        Method method = YSMClientMapper.class.getDeclaredMethod("buildMesh", RawYsmModel.RawGeometry.class,
                GeometryDescription.class, int.class, YSMClientMapper.TranslucencyScanner.class,
                boolean.class, ModelBakeCache.Geometry.class, ModelBakeCache.Geometry.class);
        method.setAccessible(true);
        return (GeoModel) method.invoke(null, raw, new GeometryDescription("fixture", 2, 1, 1, 1,
                new double[]{0, 0, 0}), 2, scanner, allCutout, previous, next);
    }

    private static YSMClientMapper.TranslucencyScanner scanner() {
        var first = image(2, 1, 0);
        var second = image(2, 1, 0);
        first.setRGB(0, 0, 0x80442211);
        second.setRGB(0, 0, 0xff112244);
        return new YSMClientMapper.TranslucencyScanner(new BufferedImage[]{first, second}, 2);
    }

    private static RawYsmModel.RawGeometry geometry() {
        var geometry = new RawYsmModel.RawGeometry();
        for (String name : List.of("LeftArm", "ysmGlowDetail", "RightArm", "Background")) {
            var bone = new RawYsmModel.RawBone();
            bone.name = name;
            bone.parentName = name.equals("ysmGlowDetail") ? "LeftArm" : "";
            geometry.bones.add(bone);
        }
        var detail = geometry.bones.get(1);
        detail.cubes.add(box(true));
        var plane = box(false);
        plane.faces = new ArrayList<>(List.of(plane.faces.getFirst()));
        detail.cubes.add(plane);
        var hidden = box(false);
        for (var face : hidden.faces) Arrays.fill(face.u, 0.75f);
        detail.cubes.add(hidden);
        geometry.bones.get(2).cubes.add(box(false));
        geometry.bones.get(3).cubes.add(box(true));
        return geometry;
    }

    private static RawYsmModel.RawCube box(boolean inverted) {
        var cube = new RawYsmModel.RawCube();
        int[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (int axis = 0; axis < 3; axis++) {
            for (int side : new int[]{-1, 1}) {
                var face = new RawYsmModel.RawFace();
                face.normal[axis] = side * (inverted ? -1 : 1);
                for (int i = 0; i < 4; i++) {
                    int corner = (side < 0) ^ inverted ? 3 - i : i;
                    face.positions[i][axis] = side * 0.5f;
                    face.positions[i][(axis + 1) % 3] = corners[corner][0] * 0.5f;
                    face.positions[i][(axis + 2) % 3] = corners[corner][1] * 0.5f;
                    face.u[i] = cube.faces.isEmpty() ? 0.25f : 0.75f;
                    face.v[i] = 0.5f;
                }
                cube.faces.add(face);
            }
        }
        return cube;
    }

    private static void assertSameMesh(GeoModel expected, GeoModel actual, int textures) {
        assertEquals(expected.bakedBones.size(), actual.bakedBones.size());
        for (int i = 0; i < expected.bakedBones.size(); i++) {
            var a = expected.bakedBones.get(i);
            var b = actual.bakedBones.get(i);
            assertEquals(a.name, b.name);
            assertEquals(a.glow, b.glow);
            assertEquals(a.parentIdx, b.parentIdx);
            assertEquals(a.partMask, b.partMask);
            assertEquals(a.cubes.size(), b.cubes.size());
            for (int j = 0; j < a.cubes.size(); j++) {
                var ac = a.cubes.get(j);
                var bc = b.cubes.get(j);
                assertEquals(ac.cullable, bc.cullable);
                assertEquals(ac.quads.size(), bc.quads.size());
                for (int k = 0; k < ac.quads.size(); k++) {
                    var aq = ac.quads.get(k);
                    var bq = bc.quads.get(k);
                    assertEquals(aq.isTranslucent, bq.isTranslucent);
                    assertArrayEquals(aq.positions, bq.positions);
                    assertArrayEquals(aq.uvs, bq.uvs);
                    assertArrayEquals(aq.normal, bq.normal);
                }
            }
        }
        for (int i = 0; i < textures; i++) assertEquals(expected.isTranslucentTexture(i), actual.isTranslucentTexture(i));
    }

    private static BufferedImage image(int width, int height, int uniform) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int alpha = uniform >= 0 ? uniform : switch ((x + 3 * y) % 5) {
                case 0 -> 0;
                case 1 -> 128;
                default -> 255;
            };
            image.setRGB(x, y, alpha << 24 | 0x345678);
        }
        return image;
    }

    private static OuterFileTexture.AlphaData alpha(BufferedImage image) {
        byte[] alpha = new byte[image.getWidth() * image.getHeight()];
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            alpha[y * image.getWidth() + x] = (byte) (image.getRGB(x, y) >>> 24);
        }
        return new OuterFileTexture.AlphaData(image.getWidth(), image.getHeight(), alpha);
    }

    private static RawYsmModel.RawFace rectangle(float x1, float y1, float x2, float y2) {
        var face = new RawYsmModel.RawFace();
        face.u = new float[]{x1, x2, x2, x1};
        face.v = new float[]{y1, y1, y2, y2};
        return face;
    }

    private static int bruteAlpha(BufferedImage[] images, RawYsmModel.RawFace face) {
        int flags = 0;
        float minU = Math.min(face.u[0], face.u[1]), maxU = Math.max(face.u[0], face.u[1]);
        float minV = Math.min(face.v[0], face.v[2]), maxV = Math.max(face.v[0], face.v[2]);
        for (var image : images) {
            if (image == null) continue;
            int x1 = (int) Math.floor(minU * image.getWidth() + 0.01f);
            int x2 = Math.max(x1, (int) Math.floor(maxU * image.getWidth() - 0.01f));
            int y1 = (int) Math.floor(minV * image.getHeight() + 0.01f);
            int y2 = Math.max(y1, (int) Math.floor(maxV * image.getHeight() - 0.01f));
            x1 = Math.max(0, Math.min(x1, image.getWidth() - 1));
            x2 = Math.max(0, Math.min(x2, image.getWidth() - 1));
            y1 = Math.max(0, Math.min(y1, image.getHeight() - 1));
            y2 = Math.max(0, Math.min(y2, image.getHeight() - 1));
            for (int y = y1; y <= y2; y++) for (int x = x1; x <= x2; x++) {
                int alpha = image.getRGB(x, y) >>> 24;
                flags |= alpha == 0 ? 2 : alpha == 255 ? 1 : 7;
            }
        }
        return flags;
    }
}
