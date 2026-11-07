package com.elfmcys.yesstevemodel.compat.iris;

import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.geckolib3.geo.JavaModelRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.Collector;
import com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.DeferredSubmissions;
import com.elfmcys.yesstevemodel.geckolib3.geo.PreparedModelMesh;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.MockMakers;
import com.elfmcys.yesstevemodel.compat.oculus.OculusCompat;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class IrisShadowRenderingTest {
    @Test
    void shadowPassRetainsGeometryCulledFromTheMainCameraWithoutChangingPreviews() {
        GeoModel mesh = mock(GeoModel.class);
        GeoModel.BakedBone bone = new GeoModel.BakedBone();
        GeoModel.BakedCube cube = new GeoModel.BakedCube();
        cube.cullable = true;
        GeoModel.BakedQuad quad = new GeoModel.BakedQuad();
        float[] backFacing = {0, 1, 1, 1, 1, 1, 1, 0, 1, 0, 0, 1};
        System.arraycopy(backFacing, 0, quad.positions, 0, backFacing.length);
        quad.normal[2] = 1;
        cube.quads.add(quad);
        bone.cubes.add(cube);
        mesh.bakedBones = List.of(bone);
        float[] parameters = new float[12];
        parameters[6] = parameters[7] = parameters[8] = 1;
        VertexConsumer consumer = mock(VertexConsumer.class, withSettings().mockMaker(MockMakers.PROXY).defaultAnswer(RETURNS_SELF));
        PoseStack poses = new PoseStack();
        try (MockedStatic<OculusCompat> iris = mockStatic(OculusCompat.class)) {
            draw(consumer, poses, mesh, parameters, false);
            verifyNoInteractions(consumer);
            iris.when(OculusCompat::isRenderingShadowPass).thenReturn(true);
            draw(consumer, poses, mesh, parameters, false);
            verify(consumer, times(4)).addVertex(anyFloat(), anyFloat(), anyFloat());
            clearInvocations(consumer);
            draw(consumer, poses, mesh, parameters, true);
            verifyNoInteractions(consumer);
        }
    }

    @Test
    void nativeSubmissionUsesTheCapturedShadowCullingFlagInsteadOfReadingIrisDuringDraw() {
        GeoModel model = mock(GeoModel.class);
        GeoModel.BakedBone bone = new GeoModel.BakedBone();
        GeoModel.BakedCube cube = new GeoModel.BakedCube();
        cube.cullable = true;
        GeoModel.BakedQuad quad = new GeoModel.BakedQuad();
        float[] backFacing = {0, 1, 1, 1, 1, 1, 1, 0, 1, 0, 0, 1};
        System.arraycopy(backFacing, 0, quad.positions, 0, backFacing.length);
        quad.normal[2] = 1;
        cube.quads.add(quad);
        bone.cubes.add(cube);
        model.bakedBones = List.of(bone);
        float[] parameters = new float[12];
        parameters[6] = parameters[7] = parameters[8] = 1;
        DeferredSubmissions submissions = new DeferredSubmissions();
        Collector vertices = new Collector();
        RenderType type = mock(RenderType.class);
        try (MockedStatic<OculusCompat> iris = mockStatic(OculusCompat.class);
             MockedStatic<CustomEntityTranslucentRenderType> types = mockStatic(CustomEntityTranslucentRenderType.class)) {
            PreparedModelMesh mesh = JavaModelRenderer.prepareMesh(new PoseStack().last(), model,
                    parameters, null, 0, 15728880, 0, 1, 1, 1, 1);
            assertEquals(4, mesh.vertexCount(), "extraction must retain faces needed by other cameras");
            JavaModelRenderer.submitPreparedMesh(submissions.nodes, new PoseStack(), new Matrix4f(), mesh, type, false, 0);
            verifyNoInteractions(submissions.nodes);
            JavaModelRenderer.submitPreparedMesh(submissions.nodes, new PoseStack(), new Matrix4f(), mesh, type, true, 0);
            assertEquals(List.of(type), submissions.types());
            assertEquals(0, vertices.vertexCount);
            submissions.draw(ignored -> vertices);
            assertEquals(4, vertices.vertexCount);
            iris.verifyNoInteractions();
        }
    }

    private static void draw(VertexConsumer consumer, PoseStack poses, GeoModel mesh, float[] parameters, boolean preview) {
        JavaModelRenderer.renderModel(consumer, poses.last(), new Matrix4f(), false, mesh, parameters,
                null, 0, 0, 15728880, 0, 1, 1, 1, 1, preview);
    }
}
