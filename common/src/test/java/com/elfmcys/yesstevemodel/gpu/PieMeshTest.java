package com.elfmcys.yesstevemodel.gpu;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PieMeshTest {
    @Test
    void fullRingPreservesHoleAndSmoothRadialAlphaWithoutAnAngularSeam() {
        var mesh = PieMesh.build(0, 0, 10, 20, 0, PieMesh.TAU, 0x80F3D08A, 1);
        assertFalse(mesh.isEmpty());
        assertEquals(0, mesh.size() % 4);
        for (var vertex : mesh) {
            double radius = Math.hypot(vertex.x(), vertex.y());
            assertTrue(radius >= 9 - 1.0e-5 && radius <= 20 + 1.0e-5);
            assertEquals(0xF3D08A, vertex.color() & 0xFFFFFF);
            int expected = (int) Math.round(128 * PieMesh.coverage(radius, 0, 10, 20,
                    PieMesh.TAU, 1, true));
            assertEquals(expected, vertex.color() >>> 24, 1);
        }
        assertTrue(mesh.stream().anyMatch(v -> (v.color() >>> 24) == 64));
        assertTrue(mesh.stream().anyMatch(v -> v.x() == 10 && v.y() == 0 && (v.color() >>> 24) == 128));
    }

    @Test
    void partialRingKeepsBothAngularEdgesAndPixelWidthFeather() {
        double span = Math.PI / 2;
        for (double radius : new double[]{20, 80}) {
            assertEquals(0, PieMesh.coverage(radius, 0, 10, 100, span, 1, false));
            assertEquals(0.5, PieMesh.coverage(radius, 0.5 / radius, 10, 100, span, 1, false), 1.0e-10);
            assertEquals(0.5, PieMesh.coverage(radius, span - 0.5 / radius, 10, 100, span, 1, false), 1.0e-10);
            assertEquals(1, PieMesh.coverage(radius, 1.0 / radius, 10, 100, span, 1, false));
        }
        var mesh = PieMesh.build(0, 0, 10, 100, 0, (float) span, 0xFFFFFFFF, 1);
        assertTrue(mesh.stream().allMatch(v -> v.x() >= -1.0e-5 && v.y() >= -1.0e-5));
        assertTrue(mesh.stream().filter(v -> v.y() == 0).allMatch(v -> (v.color() >>> 24) == 0));
        assertTrue(mesh.stream().anyMatch(v -> (v.color() >>> 24) == 255));
        assertClockwiseQuads(mesh);
    }

    @Test
    void loadingArcCanCrossZeroAndAnglesCanAdvancePastOneTurn() {
        float start = -0.2f;
        float end = 0.8f;
        var first = PieMesh.build(3, 7, 5, 8, start, end, 0xFFFFFFFF, 1);
        var wrapped = PieMesh.build(3, 7, 5, 8, start + PieMesh.TAU * 2,
                end + PieMesh.TAU * 2, 0xFFFFFFFF, 1);
        assertEquals(first.size(), wrapped.size());
        for (int i = 0; i < first.size(); i++) {
            assertEquals(first.get(i).x(), wrapped.get(i).x(), 1.0e-4);
            assertEquals(first.get(i).y(), wrapped.get(i).y(), 1.0e-4);
            assertEquals(first.get(i).color(), wrapped.get(i).color());
        }
        assertTrue(first.stream().anyMatch(v -> v.y() < 7));
        assertTrue(first.stream().anyMatch(v -> v.y() > 7));
    }

    @Test
    void hardEdgedDisksHaveCorrectWindingAreaAndNoHole() {
        var mesh = PieMesh.build(0, 0, 0, 32, 0, PieMesh.TAU, 0xFFFFFFFF, 0);
        assertTrue(mesh.stream().anyMatch(v -> v.x() == 0 && v.y() == 0));
        assertTrue(mesh.stream().allMatch(v -> v.color() == 0xFFFFFFFF));
        assertClockwiseQuads(mesh);
        double area = 0;
        for (int i = 0; i < mesh.size(); i += 4) {
            area -= twiceArea(mesh.get(i), mesh.get(i + 1), mesh.get(i + 2)) / 2;
            area -= twiceArea(mesh.get(i), mesh.get(i + 2), mesh.get(i + 3)) / 2;
        }
        assertEquals(Math.PI * 32 * 32, area, Math.PI * 32 * 32 * 0.01);
    }

    @Test
    void thinSectorsAndOverlappingFeatherBandsStayWithinOriginalMask() {
        double expected = Math.pow(0.5 * 0.5 * (3 - 2 * 0.5), 2);
        assertEquals(expected, PieMesh.coverage(10, 0.05, 0, 20, 0.1, 1, false), 1.0e-10);
        var mesh = PieMesh.build(0, 0, 10, 10.25f, 0, 0.01f, 0xFFFFFFFF, 1);
        assertFalse(mesh.isEmpty());
        assertTrue(mesh.stream().allMatch(v -> (v.color() >>> 24) < 255));
        assertClockwiseQuads(mesh);
    }

    @Test
    void deferredMeshesAreImmutableAndIndependent() {
        var first = PieMesh.build(0, 0, 2, 5, 0, PieMesh.TAU, 0xFFFFFFFF, 1);
        var snapshot = List.copyOf(first);
        var second = PieMesh.build(50, 20, 0, 8, 1, 2, 0xFF00FF00, 2);
        assertEquals(snapshot, first);
        assertNotEquals(first, second);
        assertThrows(UnsupportedOperationException.class, () -> first.add(second.getFirst()));
    }

    @Test
    void emptySpansTransparentColorsAndEmptyRadiiDoNotQueueGeometry() {
        assertTrue(PieMesh.build(0, 0, 0, 5, 1, 1, 0xFFFFFFFF, 1).isEmpty());
        assertTrue(PieMesh.build(0, 0, 0, 5, 2, 1, 0xFFFFFFFF, 1).isEmpty());
        assertTrue(PieMesh.build(0, 0, 0, 5, 0, 1, 0x00FFFFFF, 1).isEmpty());
        assertTrue(PieMesh.build(0, 0, 0, 0, 0, 1, 0xFFFFFFFF, 1).isEmpty());
        assertTrue(PieMesh.build(0, 0, 10, 5, 0, 1, 0xFFFFFFFF, 1).isEmpty());
    }

    private static void assertClockwiseQuads(List<PieMesh.Vertex> mesh) {
        for (int i = 0; i < mesh.size(); i += 4) {
            assertTrue(twiceArea(mesh.get(i), mesh.get(i + 1), mesh.get(i + 2)) <= 1.0e-5);
            assertTrue(twiceArea(mesh.get(i), mesh.get(i + 2), mesh.get(i + 3)) <= 1.0e-5);
        }
    }

    private static double twiceArea(PieMesh.Vertex a, PieMesh.Vertex b, PieMesh.Vertex c) {
        return (double) (b.x() - a.x()) * (c.y() - a.y()) - (double) (b.y() - a.y()) * (c.x() - a.x());
    }
}
