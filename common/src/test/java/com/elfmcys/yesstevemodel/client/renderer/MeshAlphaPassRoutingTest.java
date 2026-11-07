package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.geckolib3.geo.JavaModelRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.Collector;
import com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.DeferredSubmissions;
import com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.Vertex;
import com.elfmcys.yesstevemodel.geckolib3.geo.PreparedModelMesh;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.assertVertices;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real preparation/submission with deferred native collectors, not GPU or rendered-pixel validation. */
class MeshAlphaPassRoutingTest {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("test", "mixed_alpha");
    private static final int OUTLINE = 0xFF24A8E0;

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void nativePairQueuesOpaqueBeforeTransparentAndDrawsTheSameOwnedMesh() {
        try (Fixture fixture = new Fixture(true)) {
            fixture.submit(fixture.base, 0);
            assertEquals(List.of(fixture.opaque, fixture.transparent), fixture.submissions.types());
            assertTrue(fixture.drawn.isEmpty(), "submission must leave callbacks deferred");
            fixture.draw();
            fixture.assertGeometry(fixture.opaque);
            fixture.assertGeometry(fixture.transparent);
        }
    }

    @Test
    void unavailablePipelinesKeepTheOriginalNativeTypeAndGeometry() {
        try (Fixture fixture = new Fixture(false)) {
            fixture.submit(fixture.base, 0);
            assertEquals(List.of(fixture.base), fixture.submissions.types());
            fixture.draw();
            fixture.assertGeometry(fixture.base);
            fixture.types.verify(() -> CustomEntityTranslucentRenderType.opaquePass(TEXTURE), never());
            fixture.types.verify(() -> CustomEntityTranslucentRenderType.transparentPass(TEXTURE), never());
        }
    }

    @Test
    void unrelatedNativeTypePassesThroughWithoutRecursiveAlphaDispatch() {
        try (Fixture fixture = new Fixture(true)) {
            RenderType cutout = mock(RenderType.class);
            fixture.submit(cutout, 0);
            assertEquals(List.of(cutout), fixture.submissions.types());
            fixture.draw();
            fixture.assertGeometry(cutout);
            fixture.types.verify(CustomEntityTranslucentRenderType::alphaPassesReady, never());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void pairAndFallbackEachAddExactlyOneTintedOutline(boolean ready) {
        try (Fixture fixture = new Fixture(ready)) {
            fixture.submit(fixture.base, OUTLINE);
            assertEquals(ready ? List.of(fixture.opaque, fixture.transparent, fixture.outline)
                    : List.of(fixture.base, fixture.outline), fixture.submissions.types());
            fixture.draw();
            if (ready) {
                fixture.assertGeometry(fixture.opaque);
                fixture.assertGeometry(fixture.transparent);
            } else {
                fixture.assertGeometry(fixture.base);
            }
            fixture.assertOutline();
        }
    }

    @Test
    void outlineOnlySubmissionDoesNotDuplicateItselfOrLoseItsTint() {
        try (Fixture fixture = new Fixture(true)) {
            fixture.submit(fixture.outline, OUTLINE);
            assertEquals(List.of(fixture.outline), fixture.submissions.types());
            fixture.draw();
            fixture.assertOutline();
            verify(fixture.outline, never()).outline();
        }
    }

    @Test
    void reloadedPipelineReadinessChangesRoutingWithoutReextractingTheMesh() {
        try (Fixture fixture = new Fixture(false)) {
            fixture.submit(fixture.base, 0);
            assertEquals(List.of(fixture.base), fixture.submissions.types());
            fixture.draw();
            fixture.assertGeometry(fixture.base);
            fixture.submissions.reset();
            fixture.ready = true;
            fixture.submit(fixture.base, 0);
            assertEquals(List.of(fixture.opaque, fixture.transparent), fixture.submissions.types());
            fixture.draw();
            fixture.assertGeometry(fixture.opaque);
            fixture.assertGeometry(fixture.transparent);
        }
    }

    @Test
    void emptyAndCompletelyCulledMeshesDoNotSubmitAnyNativeNodes() {
        try (Fixture fixture = new Fixture(true)) {
            fixture.pose.scale(-1, 1, 1);
            fixture.submit(fixture.base, OUTLINE);
            verifyNoInteractions(fixture.submissions.nodes);
            fixture.model.bakedBones = List.of();
            PreparedModelMesh empty = fixture.prepare();
            assertTrue(empty.isEmpty());
            JavaModelRenderer.submitPreparedMesh(fixture.submissions.nodes, new PoseStack(), new Matrix4f(),
                    empty, fixture.base, true, OUTLINE);
            verifyNoInteractions(fixture.submissions.nodes);
            fixture.types.verifyNoInteractions();
        }
    }

    private static final class Fixture implements AutoCloseable {
        final RenderType base = mock(RenderType.class), opaque = mock(RenderType.class),
                transparent = mock(RenderType.class), outline = mock(RenderType.class);
        final GeoModel model = mock(GeoModel.class);
        final PoseStack pose = new PoseStack();
        final float[] parameters = new float[12];
        final DeferredSubmissions submissions = new DeferredSubmissions();
        final Map<RenderType, Collector> drawn = new IdentityHashMap<>();
        final MockedStatic<CustomEntityTranslucentRenderType> types = mockStatic(CustomEntityTranslucentRenderType.class);
        final PreparedModelMesh mesh;
        final Collector expected = new Collector();
        boolean ready;

        Fixture(boolean ready) {
            this.ready = ready;
            GeoModel.BakedBone bone = new GeoModel.BakedBone();
            GeoModel.BakedCube cube = new GeoModel.BakedCube();
            cube.cullable = true;
            GeoModel.BakedQuad quad = new GeoModel.BakedQuad();
            float[] positions = {0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1};
            System.arraycopy(positions, 0, quad.positions, 0, positions.length);
            for (int i = 0; i < quad.uvs.length; i++) quad.uvs[i] = i / 8f;
            quad.normal[2] = 1;
            cube.quads.add(quad);
            bone.cubes.add(cube);
            model.bakedBones = List.of(bone);
            parameters[6] = parameters[7] = parameters[8] = 1;
            mesh = prepare();
            mesh.emit(expected);
            assertEquals(4, expected.vertexCount);
            when(base.outline()).thenReturn(Optional.of(outline));
            when(outline.isOutline()).thenReturn(true);
            types.when(() -> CustomEntityTranslucentRenderType.textureOf(base)).thenReturn(TEXTURE);
            types.when(CustomEntityTranslucentRenderType::alphaPassesReady).thenAnswer(call -> this.ready);
            types.when(() -> CustomEntityTranslucentRenderType.opaquePass(TEXTURE)).thenReturn(opaque);
            types.when(() -> CustomEntityTranslucentRenderType.transparentPass(TEXTURE)).thenReturn(transparent);
        }

        PreparedModelMesh prepare() {
            return JavaModelRenderer.prepareMesh(new PoseStack().last(), model, parameters, new float[4],
                    0, 123, 456, .6f, .7f, .8f, .9f);
        }

        void submit(RenderType type, int outlineColor) {
            JavaModelRenderer.submitPreparedMesh(submissions.nodes, pose, new Matrix4f(), mesh, type, false, outlineColor);
        }

        void draw() { submissions.draw(type -> drawn.computeIfAbsent(type, ignored -> new Collector())); }
        void assertGeometry(RenderType type) { assertVertices(expected.vertices, drawn.get(type).vertices); }

        void assertOutline() {
            List<Vertex> tinted = expected.vertices.stream().map(vertex -> new Vertex(vertex.x(), vertex.y(), vertex.z(),
                    OUTLINE, vertex.u(), vertex.v(), vertex.overlay(), vertex.light(), vertex.nx(), vertex.ny(), vertex.nz())).toList();
            assertVertices(tinted, drawn.get(outline).vertices);
        }

        @Override public void close() { types.close(); }
    }
}
