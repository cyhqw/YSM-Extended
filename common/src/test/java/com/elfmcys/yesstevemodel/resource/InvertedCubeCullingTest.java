package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.resource.models.GeometryDescription;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InvertedCubeCullingTest {
    @Test
    void invertedWindingWithMatchingNormalsStillNeedsCulling() {
        assertTrue(CubeFaceCulling.hasInvertedFaces(box(true, 1, 1, 1)));
        assertFalse(CubeFaceCulling.hasInvertedFaces(box(false, 1, 1, 1)));
    }

    @Test
    void zeroVolumeDoesNotEraseTheInvertedCuboidsOtherAxes() {
        assertTrue(CubeFaceCulling.hasInvertedFaces(box(true, 0, 1, 1)));
        assertFalse(CubeFaceCulling.hasInvertedFaces(box(false, 0, 1, 1)));
    }

    @Test
    void openAndCollapsedGeometryDoesNotAcquireAnInside() {
        var open = box(true, 1, 1, 1);
        open.faces = open.faces.subList(0, 4);
        assertFalse(CubeFaceCulling.hasInvertedFaces(open));
        assertFalse(CubeFaceCulling.hasInvertedFaces(plane()));
        assertFalse(CubeFaceCulling.hasInvertedFaces(box(true, 0, 0, 0)));
    }

    @Test
    void oneReversedNormalDoesNotMakeAnInvertedCuboid() {
        var cube = box(false, 1, 1, 1);
        cube.faces.getFirst().normal[0] *= -1;
        assertFalse(CubeFaceCulling.hasInvertedFaces(cube));
    }

    @Test
    void nearCoplanarNoiseIsBelowTheRelativeTolerance() {
        var cube = box(false, 1e-7f, 1, 1);
        cube.faces.get(0).normal[0] *= -1;
        cube.faces.get(1).normal[0] *= -1;
        assertFalse(CubeFaceCulling.hasInvertedFaces(cube));
    }

    @ParameterizedTest
    @ValueSource(floats = {0.0001f, 1, 1000})
    void rotationTranslationAndScalePreserveFacing(float scale) {
        for (boolean inverted : List.of(false, true)) {
            var cube = box(inverted, scale, scale * 2, scale * 3);
            for (var face : cube.faces) {
                rotate(face.normal);
                for (float[] point : face.positions) {
                    rotate(point);
                    point[0] += 50 * scale;
                    point[1] -= 30 * scale;
                    point[2] += 10 * scale;
                }
            }
            assertEquals(inverted, CubeFaceCulling.hasInvertedFaces(cube));
        }
    }

    @Test
    void nonfiniteInputDoesNotForceCulling() {
        var cube = box(true, 1, 1, 1);
        cube.faces.getFirst().positions[0][0] = Float.NaN;
        assertFalse(CubeFaceCulling.hasInvertedFaces(cube));
    }

    @ParameterizedTest
    @ValueSource(ints = {128, 255})
    void bakingKeepsInvertedShellFacingAfterFiveFacesBecomeInvisible(int alpha) throws Exception {
        var cube = box(true, 1, 1, 1);
        var baked = bake(alpha, cube);
        assertEquals(1, baked.size());
        assertEquals(1, baked.getFirst().quads.size());
        assertTrue(baked.getFirst().cullable);
    }

    @Test
    void cullingTheShellDoesNotChangeAdjacentPlanesOrOrdinaryCutoutCubes() throws Exception {
        var shell = box(true, 1, 1, 1);
        var plane = plane();
        var ordinary = box(false, 1, 1, 1);
        var baked = bake(255, shell, plane, ordinary);
        assertEquals(3, baked.size());
        assertTrue(baked.get(0).cullable);
        assertFalse(baked.get(1).cullable, "The next plane in the same bone remains double-sided");
        assertFalse(baked.get(2).cullable, "An ordinary alpha-cutout cube retains its previous routing");
    }

    private static List<GeoModel.BakedCube> bake(int alpha, RawYsmModel.RawCube... cubes) throws Exception {
        var geometry = new RawYsmModel.RawGeometry();
        var bone = new RawYsmModel.RawBone();
        bone.name = "fixture";
        bone.cubes.addAll(List.of(cubes));
        geometry.bones.add(bone);
        var image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, (alpha << 24) | 0x6639b4);
        var scanner = new YSMClientMapper.TranslucencyScanner(new BufferedImage[]{image}, 1);
        Method method = YSMClientMapper.class.getDeclaredMethod("buildMesh", RawYsmModel.RawGeometry.class,
                GeometryDescription.class, int.class, YSMClientMapper.TranslucencyScanner.class, boolean.class);
        method.setAccessible(true);
        var model = (GeoModel) method.invoke(null, geometry,
                new GeometryDescription("fixture", 2, 1, 1, 1, new double[]{0, 0, 0}), 1, scanner, false);
        return model.bakedBones.getFirst().cubes;
    }

    private static RawYsmModel.RawCube plane() {
        var cube = box(false, 0, 1, 1);
        cube.faces = List.of(cube.faces.getFirst());
        return cube;
    }

    private static RawYsmModel.RawCube box(boolean inverted, float sx, float sy, float sz) {
        var cube = new RawYsmModel.RawCube();
        float[] size = {sx, sy, sz};
        int[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (int axis = 0; axis < 3; axis++) {
            for (int side : new int[]{-1, 1}) {
                var face = new RawYsmModel.RawFace();
                face.normal[axis] = side * (inverted ? -1 : 1);
                for (int i = 0; i < 4; i++) {
                    int corner = (side < 0) ^ inverted ? 3 - i : i;
                    face.positions[i][axis] = side * size[axis] / 2;
                    face.positions[i][(axis + 1) % 3] = corners[corner][0] * size[(axis + 1) % 3] / 2;
                    face.positions[i][(axis + 2) % 3] = corners[corner][1] * size[(axis + 2) % 3] / 2;
                    face.u[i] = cube.faces.isEmpty() ? 0.25f : 0.75f;
                    face.v[i] = 0.5f;
                }
                cube.faces.add(face);
            }
        }
        return cube;
    }

    private static void rotate(float[] vector) {
        float x = vector[0], y = vector[1];
        vector[0] = (float) (x * Math.cos(0.7) - y * Math.sin(0.7));
        vector[1] = (float) (x * Math.sin(0.7) + y * Math.cos(0.7));
    }
}
