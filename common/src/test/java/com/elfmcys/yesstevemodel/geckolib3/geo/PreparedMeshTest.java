package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.Collector;
import com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.DeferredSubmissions;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mockito.MockedStatic;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.assertVertices;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PreparedMeshTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void bothDeferredPassesMatchIndependentOldVerticesAndLocators() {
        try (Fixture fixture = new Fixture(7, 2, true)) {
            fixture.model.bakedBones.get(1).parentIdx = 0;
            fixture.model.bakedBones.get(4).parentIdx = 3;
            fixture.params[9] = 1; // Hiding parent cubes does not hide child cubes.
            fixture.params[3 * 12 + 10] = 1;
            fixture.params[5 * 12 + 6] = fixture.params[5 * 12 + 7] = fixture.params[5 * 12 + 8] = 0;
            for (int mask : new int[]{0, 1, 2, 3}) {
                fixture.mask = mask;
                Collector expected = new Collector();
                float[] expectedState = new float[28];
                fixture.legacy(expected, expectedState);
                PreparedModelMesh mesh = fixture.prepare();
                fixture.submit(mesh);

                assertEquals(0, fixture.opaqueVertices.vertexCount, "submit must not draw immediately");
                assertEquals(0, fixture.transparentVertices.vertexCount);
                assertEquals(List.of(fixture.opaque, fixture.transparent), fixture.submissions.types());
                fixture.draw();
                assertVertices(expected.vertices, fixture.opaqueVertices.vertices);
                assertVertices(expected.vertices, fixture.transparentVertices.vertices);
                assertArrayEquals(expectedState, fixture.state);
                fixture.reset();
            }
        }
    }

    @Test
    void splitLocalAndWorldTransformsMatchTheIndependentCombinedPose() {
        try (Fixture fixture = new Fixture(5, 2, true)) {
            fixture.localPose.last().pose().translation(.4f, -.3f, .2f).rotateY(.3f).scale(.7f, 1.2f, .9f);
            fixture.localPose.last().pose().normal(fixture.localPose.last().normal());
            fixture.worldPose.last().pose().translation(1.3f, -.8f, -4f).rotateZ(.2f).scale(-1.1f, .9f, 1.2f);
            fixture.worldPose.last().pose().normal(fixture.worldPose.last().normal());
            fixture.projection.setPerspective(1.1f, 1.6f, .05f, 128f);
            Collector expected = new Collector();
            float[] expectedState = new float[fixture.state.length];
            fixture.legacy(expected, expectedState);
            fixture.optimized();

            assertFalse(expected.vertices.isEmpty());
            assertVertices(expected.vertices, fixture.opaqueVertices.vertices);
            assertVertices(expected.vertices, fixture.transparentVertices.vertices);
            assertArrayEquals(expectedState, fixture.state);
        }
    }

    @Test
    void deferredCallbacksOwnGeometryAfterSourceAndScratchAreReused() {
        try (Fixture fixture = new Fixture(7, 2, true)) {
            fixture.worldPose.translate(.25f, -.5f, -2);
            Collector expected = new Collector();
            fixture.legacy(expected, new float[fixture.state.length]);
            PreparedModelMesh mesh = fixture.prepare();
            fixture.submit(mesh);
            assertEquals(0, fixture.opaqueVertices.vertexCount);

            // Mutate after submission, while both native callbacks are still queued.
            Arrays.fill(fixture.params, 91);
            Arrays.fill(fixture.state, 92);
            fixture.localPose.last().pose().zero();
            fixture.localPose.last().normal().zero();
            fixture.worldPose.last().pose().zero();
            fixture.worldPose.last().normal().zero();
            fixture.projection.zero();
            for (GeoModel.BakedBone bone : fixture.model.bakedBones) {
                bone.pivotX = 100;
                bone.glow = !bone.glow;
                for (GeoModel.BakedCube cube : bone.cubes) {
                    cube.cullable = !cube.cullable;
                    for (GeoModel.BakedQuad quad : cube.quads) {
                        Arrays.fill(quad.positions, 101);
                        Arrays.fill(quad.uvs, 102);
                        Arrays.fill(quad.normal, 103);
                    }
                }
            }
            try (MeshRenderScratch reused = MeshRenderScratch.acquire(7, 56)) {
                assertNotNull(reused);
                for (Matrix4f matrix : reused.matrices) matrix.zero();
                for (int i = 0; i < 56; i++) reused.vertex(200, 201, 202, 203, 204, 205, 1, 0, 0);
                fixture.draw();
            }
            assertFalse(expected.vertices.isEmpty());
            assertVertices(expected.vertices, fixture.opaqueVertices.vertices);
            assertVertices(expected.vertices, fixture.transparentVertices.vertices);
            for (float value : fixture.state) assertEquals(92f, value, "callback must not recalculate pivots");
        }
    }

    @Test
    void nestedLeasesDoNotOverwriteOuterGeometryAndShareTheMemoryLimit() {
        try (MeshRenderScratch outer = MeshRenderScratch.acquire(1, 800_000)) {
            assertNotNull(outer);
            assertNull(MeshRenderScratch.acquire(1, 200_000));
            outer.vertex(1, 2, 3, .25f, .5f, 123, 0, 1, 0);
            try (MeshRenderScratch nested = MeshRenderScratch.acquire(1, 4)) {
                assertNotNull(nested);
                assertNotSame(outer, nested);
                nested.vertex(9, 8, 7, 0, 0, 456, 1, 0, 0);
            }
            assertOuterVertex(outer);
        }
        assertNull(MeshRenderScratch.acquire(-1, 0));
        assertNull(MeshRenderScratch.acquire(1, Integer.MAX_VALUE));
    }

    @Test
    void exhaustedPoolUsesOwnedChunksAndTransientMatricesWithoutDamagingTheOuterLease() {
        int capacity = (int) ((MeshRenderScratch.MAX_BYTES - MeshRenderScratch.bytesFor(1, 0)) / 36.25);
        while (MeshRenderScratch.bytesFor(1, capacity + 1) <= MeshRenderScratch.MAX_BYTES) capacity++;
        while (MeshRenderScratch.bytesFor(1, capacity) > MeshRenderScratch.MAX_BYTES) capacity--;
        try (Fixture fixture = new Fixture(4, 512, true);
             MeshRenderScratch outer = MeshRenderScratch.acquire(1, capacity)) {
            assertNotNull(outer);
            assertNull(MeshRenderScratch.acquire(4, 0), "force even matrix-only preparation to fall back");
            outer.vertex(1, 2, 3, .25f, .5f, 123, 0, 1, 0);
            Collector expected = new Collector();
            float[] expectedState = new float[fixture.state.length];
            fixture.legacy(expected, expectedState);
            PreparedModelMesh mesh = fixture.prepare();
            assertEquals(8192, mesh.vertexCount(), "preparation retains faces across multiple owned chunks");
            fixture.submit(mesh);
            fixture.draw();
            assertVertices(expected.vertices, fixture.opaqueVertices.vertices);
            assertVertices(expected.vertices, fixture.transparentVertices.vertices);
            assertArrayEquals(expectedState, fixture.state);
            assertOuterVertex(outer);
        }
    }

    private static void assertOuterVertex(MeshRenderScratch outer) {
        Collector collected = new Collector();
        outer.emit(collected, 321, 1, 1, 1, 1);
        assertEquals(1, collected.vertexCount);
        assertEquals(1f, collected.vertices.getFirst().x());
        assertEquals(123, collected.vertices.getFirst().light());
    }

    /** Explicit opt-in: three CPU/allocated-byte rounds, never an FPS benchmark. */
    @Test
    @EnabledIfSystemProperty(named = "ysm.renderBenchmark", matches = "true")
    void benchmarkOldAndPreparedJavaGeometry() {
        try (Fixture fixture = new Fixture(160, 6, false)) {
            Collector baseline = new Collector(false);
            for (int i = 0; i < 150; i++) {
                fixture.legacy(baseline, fixture.state);
                fixture.legacy(baseline, fixture.state);
                fixture.optimized();
            }
            var allocations = ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                    && bean.isThreadAllocatedMemorySupported() ? bean : null;
            if (allocations != null && !allocations.isThreadAllocatedMemoryEnabled()) allocations.setThreadAllocatedMemoryEnabled(true);
            long thread = Thread.currentThread().threadId();
            int iterations = 200;
            for (int round = 1; round <= 3; round++) {
                baseline.reset();
                fixture.reset();
                long beforeBytes = allocations == null ? 0 : allocations.getThreadAllocatedBytes(thread);
                long start = System.nanoTime();
                for (int i = 0; i < iterations; i++) {
                    fixture.legacy(baseline, fixture.state);
                    fixture.legacy(baseline, fixture.state);
                }
                long oldNanos = System.nanoTime() - start;
                long oldBytes = allocations == null ? -1 : allocations.getThreadAllocatedBytes(thread) - beforeBytes;
                beforeBytes = allocations == null ? 0 : allocations.getThreadAllocatedBytes(thread);
                start = System.nanoTime();
                for (int i = 0; i < iterations; i++) fixture.optimized();
                long newNanos = System.nanoTime() - start;
                long newBytes = allocations == null ? -1 : allocations.getThreadAllocatedBytes(thread) - beforeBytes;
                assertEquals(baseline.vertexCount, fixture.opaqueVertices.vertexCount + fixture.transparentVertices.vertexCount);
                System.out.printf("RENDER_BENCH round=%d iterations=%d old_ms=%.3f prepared_ms=%.3f old_bytes=%d prepared_bytes=%d vertices=%d%n",
                        round, iterations, oldNanos / 1e6, newNanos / 1e6, oldBytes, newBytes, baseline.vertexCount);
            }
        }
    }

    private static final class Fixture implements AutoCloseable {
        final GeoModel model = mock(GeoModel.class);
        final PoseStack localPose = new PoseStack(), worldPose = new PoseStack();
        final Matrix4f projection = new Matrix4f();
        final float[] params, state;
        final DeferredSubmissions submissions = new DeferredSubmissions();
        final RenderType base = mock(RenderType.class), opaque = mock(RenderType.class), transparent = mock(RenderType.class);
        final Collector opaqueVertices, transparentVertices;
        final Identifier texture = Identifier.fromNamespaceAndPath("test", "prepared_mesh");
        final MockedStatic<CustomEntityTranslucentRenderType> types = mockStatic(CustomEntityTranslucentRenderType.class);
        int mask;

        Fixture(int bones, int quads, boolean record) {
            params = new float[bones * 12];
            state = new float[bones * 4];
            model.bakedBones = new ArrayList<>();
            for (int i = 0; i < bones; i++) {
                GeoModel.BakedBone bone = new GeoModel.BakedBone();
                bone.partMask = i % 4;
                bone.glow = (i & 1) != 0;
                bone.pivotX = i * .4f;
                GeoModel.BakedCube cube = new GeoModel.BakedCube();
                cube.cullable = (i & 1) == 0;
                for (int q = 0; q < quads; q++) {
                    GeoModel.BakedQuad quad = new GeoModel.BakedQuad();
                    float[] positions = q % 2 == 0
                            ? new float[]{0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1}
                            : new float[]{0, 1, 1, 1, 1, 1, 1, 0, 1, 0, 0, 1};
                    System.arraycopy(positions, 0, quad.positions, 0, 12);
                    for (int j = 0; j < 8; j++) quad.uvs[j] = j * .125f;
                    quad.normal[2] = 1;
                    cube.quads.add(quad);
                }
                bone.cubes.add(cube);
                model.bakedBones.add(bone);
                int offset = i * 12;
                params[offset] = .1f;
                params[offset + 1] = -.2f;
                params[offset + 3] = .25f;
                params[offset + 6] = (i & 1) == 0 ? -1 : 1;
                params[offset + 7] = .8f;
                params[offset + 8] = 1.3f;
                params[offset + 11] = 1;
            }
            types.when(() -> CustomEntityTranslucentRenderType.textureOf(base)).thenReturn(texture);
            types.when(CustomEntityTranslucentRenderType::alphaPassesReady).thenReturn(true);
            types.when(() -> CustomEntityTranslucentRenderType.opaquePass(texture)).thenReturn(opaque);
            types.when(() -> CustomEntityTranslucentRenderType.transparentPass(texture)).thenReturn(transparent);
            opaqueVertices = new Collector(record);
            transparentVertices = new Collector(record);
        }

        void legacy(Collector consumer, float[] pivots) {
            PoseStack combined = new PoseStack();
            combined.last().pose().set(worldPose.last().pose()).mul(localPose.last().pose());
            combined.last().normal().set(worldPose.last().normal()).mul(localPose.last().normal());
            LegacyJavaMeshReference.renderModel(consumer, combined.last(), projection, false, model, params, pivots,
                    0, mask, 123, 456, .6f, .7f, .8f, .9f, false);
        }

        PreparedModelMesh prepare() {
            return JavaModelRenderer.prepareMesh(localPose.last(), model, params, state,
                    mask, 123, 456, .6f, .7f, .8f, .9f);
        }

        void submit(PreparedModelMesh mesh) {
            submissions.reset();
            JavaModelRenderer.submitPreparedMesh(submissions.nodes, worldPose, projection, mesh, base, false, 0);
        }

        void draw() { submissions.draw(type -> type == opaque ? opaqueVertices : transparentVertices); }
        void optimized() { submit(prepare()); draw(); }
        void reset() { submissions.reset(); opaqueVertices.reset(); transparentVertices.reset(); }
        @Override public void close() { types.close(); }
    }
}
