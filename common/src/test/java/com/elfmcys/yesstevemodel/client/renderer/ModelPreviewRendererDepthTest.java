package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState.BlockEntry;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState.EntityEntry;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState.Entry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** PIP owns local depth; GUI layer placement is a copied two-dimensional transform. */
class ModelPreviewRendererDepthTest {
    @Test
    void animationPreviewRotationPreservesItsLocalAnchorWithoutGuiDepthOrScale() {
        for (float pitch : new float[]{-70, 0, 10, 35}) {
            Matrix4f transform = ModelPreviewRenderer.animationPreviewTransform(pitch);
            assertVector(new Vector3f(0, .8f, 0), transform.transformPosition(new Vector3f()));
            for (Vector3f point : points()) {
                assertVector(rotatedPreviewPoint(point, pitch - 10, .8f),
                        transform.transformPosition(new Vector3f(point)));
            }
            assertEquals(0, transform.m32());
        }
    }

    @Test
    void gridPreviewScreenOffsetNeverBecomesAScaledModelTranslation() {
        for (boolean disableRotation : new boolean[]{false, true}) {
            Matrix4f transform = ModelPreviewRenderer.gridPreviewTransform(disableRotation);
            assertVector(new Vector3f(), transform.transformPosition(new Vector3f()));
            for (Vector3f point : points()) {
                assertVector(rotatedPreviewPoint(point, disableRotation ? 0 : -10, 0),
                        transform.transformPosition(new Vector3f(point)));
            }
        }
    }

    @Test
    void paperdollKeepsItsScreenFacingRotationWithNoAccumulatedHudZ() {
        double screenAngle = Math.toRadians(180.1);
        for (float bodyYaw : new float[]{-140, 0, 65}) {
            for (float yawOffset : new float[]{-30, 5, 90}) {
                Matrix4f transform = ModelPreviewRenderer.paperdollTransform(bodyYaw, yawOffset);
                assertVector(new Vector3f(), transform.transformPosition(new Vector3f()));
                double yaw = Math.toRadians(bodyYaw + yawOffset - 180);
                for (Vector3f point : points()) {
                    double x = Math.cos(yaw) * point.x + Math.sin(yaw) * point.z;
                    Vector3f expected = new Vector3f(
                            (float) (Math.cos(screenAngle) * x - Math.sin(screenAngle) * point.y),
                            (float) (Math.sin(screenAngle) * x + Math.cos(screenAngle) * point.y),
                            (float) (-Math.sin(yaw) * point.x + Math.cos(yaw) * point.z));
                    assertVector(expected, transform.transformPosition(new Vector3f(point)));
                }
            }
        }
    }

    @Test
    void sceneOwnsItsEntryListGuiTransformAndCameraUntilDeferredDrawing() {
        EntityRenderState entity = mock(EntityRenderState.class);
        BlockModelRenderState ground = mock(BlockModelRenderState.class);
        Matrix4f entityTransform = new Matrix4f().translation(1, 2, 3).rotateY(.4f);
        Matrix4f groundTransform = new Matrix4f().translation(-.5f, -1, -.5f);
        Matrix4f expectedEntity = new Matrix4f(entityTransform);
        Matrix4f expectedGround = new Matrix4f(groundTransform);
        Matrix3x2f gui = new Matrix3x2f().translate(5, 7).scale(2, 3);
        Matrix3x2f expectedGui = new Matrix3x2f(gui);
        Quaternionf camera = new Quaternionf().rotationXYZ(.2f, .3f, .4f);
        Quaternionf expectedCamera = new Quaternionf(camera);
        EntityEntry entityEntry = new EntityEntry(entity, entityTransform);
        BlockEntry groundEntry = new BlockEntry(ground, groundTransform);
        List<Entry> entries = new ArrayList<>(List.of(groundEntry, entityEntry));
        PreviewSceneRenderState scene = new PreviewSceneRenderState(entries, 10, 20, 110, 100,
                40, 40, 70, gui, null, camera);

        entries.clear();
        entityTransform.zero();
        groundTransform.zero();
        gui.zero();
        camera.identity();

        assertEquals(List.of(groundEntry, entityEntry), scene.entries());
        assertThrows(UnsupportedOperationException.class, () -> scene.entries().clear());
        assertSame(entity, entityEntry.state());
        assertSame(ground, groundEntry.state());
        assertTrue(expectedEntity.equals(entityEntry.transform(), 0));
        assertTrue(expectedGround.equals(groundEntry.transform(), 0));
        assertTrue(expectedGui.equals(scene.pose(), 0));
        assertTrue(expectedCamera.equals(scene.cameraRotation(), 0));
        assertEquals(new ScreenRectangle(25, 67, 200, 240), scene.bounds());
        verifyNoInteractions(entity, ground);
    }

    @Test
    void mutableAccessorsCannotChangeAPreparedScene() {
        Matrix4f transform = new Matrix4f().translation(4, 5, 6);
        EntityEntry entity = new EntityEntry(mock(EntityRenderState.class), transform);
        BlockEntry block = new BlockEntry(mock(BlockModelRenderState.class), transform);
        Matrix3x2f gui = new Matrix3x2f().translate(2, 3);
        Quaternionf camera = new Quaternionf().rotationY(.7f);
        PreviewSceneRenderState scene = scene(List.of(entity, block), gui, null, camera);
        ScreenRectangle originalBounds = scene.bounds();

        entity.transform().zero();
        block.transform().zero();
        scene.cameraRotation().identity();
        // The interface permits a read-only view; mutable implementations must still be owned copies.
        if (scene.pose() instanceof Matrix3x2f exportedPose) exportedPose.zero();

        assertTrue(transform.equals(entity.transform(), 0));
        assertTrue(transform.equals(block.transform(), 0));
        assertTrue(gui.equals(scene.pose(), 0));
        assertTrue(camera.equals(scene.cameraRotation(), 0));
        assertEquals(originalBounds, scene.bounds());
    }

    @Test
    void laterPreviewsCanReuseScratchTransformsWithoutMovingEarlierPictures() {
        Matrix4f transform = new Matrix4f().translation(1, 2, -3);
        Matrix3x2f gui = new Matrix3x2f().translate(10, 20);
        Quaternionf camera = new Quaternionf().rotationX(.25f);
        EntityRenderState firstEntity = mock(EntityRenderState.class);
        EntityRenderState secondEntity = mock(EntityRenderState.class);
        PreviewSceneRenderState first = scene(List.of(new EntityEntry(firstEntity, transform)),
                gui, null, camera);
        transform.translation(8, 9, 10);
        gui.translation(100, 200);
        camera.rotationY(1.5f);
        PreviewSceneRenderState second = scene(List.of(new EntityEntry(secondEntity, transform)),
                gui, null, camera);

        assertEquals(-3, first.entries().getFirst().transform().m32());
        assertEquals(10, second.entries().getFirst().transform().m32());
        assertEquals(10, first.pose().m20());
        assertEquals(100, second.pose().m20());
        assertTrue(new Quaternionf().rotationX(.25f).equals(first.cameraRotation(), 0));
        assertTrue(camera.equals(second.cameraRotation(), 0));
        assertNotSame(first.entries(), second.entries());
    }

    @Test
    void guiTransformAndScissorDetermineOnlyThePictureBounds() {
        Matrix3x2f gui = new Matrix3x2f().translate(5, 7).scale(2, 3);
        ScreenRectangle clip = new ScreenRectangle(30, 70, 40, 50);
        Matrix4f transform = new Matrix4f().translation(0, .8f, 0).rotateX(.2f);
        EntityEntry entry = new EntityEntry(mock(EntityRenderState.class), transform);
        PreviewSceneRenderState clipped = new PreviewSceneRenderState(List.of(entry),
                10, 20, 110, 100, 40, 40, 70, gui, clip, new Quaternionf());
        PreviewSceneRenderState outside = new PreviewSceneRenderState(List.of(entry),
                10, 20, 110, 100, 40, 40, 70, gui,
                new ScreenRectangle(500, 500, 20, 20), new Quaternionf());

        assertEquals(clip, clipped.scissorArea());
        assertEquals(clip, clipped.bounds());
        assertNull(outside.bounds());
        assertTrue(transform.equals(clipped.entries().getFirst().transform(), 0));
        assertTrue(transform.equals(outside.entries().getFirst().transform(), 0));
    }

    @Test
    void anchorOffsetsRecoverRequestedPlacementAtEveryPreviewScale() {
        for (float scale : new float[]{.5f, 1, 40, 85.82694f}) {
            PreviewSceneRenderState scene = new PreviewSceneRenderState(List.of(),
                    0, 0, 320, 180, scale, 40, 110,
                    new Matrix3x2f().translate(500, 600), null, new Quaternionf());

            assertEquals(40, (scene.x0() + scene.x1()) * .5f + scene.offsetX() * scene.scale(), 1E-4f);
            assertEquals(110, (scene.y0() + scene.y1()) * .5f + scene.offsetY() * scene.scale(), 1E-4f);
            assertEquals(scale, scene.scale());
            assertEquals(new ScreenRectangle(500, 600, 320, 180), scene.bounds());
        }
    }

    @Test
    void entriesSubmitOnlyExtractedNativeStatesAndLeaveTheCallerPoseUntouched() {
        EntityRenderState entity = mock(EntityRenderState.class);
        BlockModelRenderState block = mock(BlockModelRenderState.class);
        EntityRenderDispatcher dispatcher = mock(EntityRenderDispatcher.class);
        CameraRenderState camera = mock(CameraRenderState.class);
        SubmitNodeCollector nodes = mock(SubmitNodeCollector.class);
        PoseStack pose = new PoseStack();
        pose.translate(3, 4, 5);
        Matrix4f original = new Matrix4f(pose.last().pose());
        EntityEntry entityEntry = new EntityEntry(entity, new Matrix4f());
        BlockEntry blockEntry = new BlockEntry(block, new Matrix4f());
        verifyNoInteractions(dispatcher, nodes, entity, block);

        entityEntry.submit(dispatcher, camera, pose, nodes);
        blockEntry.submit(dispatcher, camera, pose, nodes);

        verify(dispatcher).submit(same(entity), same(camera), eq(0d), eq(0d), eq(0d), same(pose), same(nodes));
        verify(block).submit(pose, nodes, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
        verifyNoMoreInteractions(dispatcher, block);
        verifyNoInteractions(entity, nodes);
        assertTrue(original.equals(pose.last().pose(), 0));
        assertTrue(pose.isEmpty());
    }

    private static PreviewSceneRenderState scene(List<? extends Entry> entries, Matrix3x2f pose,
                                                 ScreenRectangle scissor, Quaternionf camera) {
        return new PreviewSceneRenderState(entries, 0, 0, 320, 180, 40, 40, 110, pose, scissor, camera);
    }

    private static List<Vector3f> points() {
        return List.of(new Vector3f(1, 0, 0), new Vector3f(0, 1, 0),
                new Vector3f(0, 0, 1), new Vector3f(-2, 1.5f, 3));
    }

    private static Vector3f rotatedPreviewPoint(Vector3f point, float pitch, float anchorY) {
        double angle = Math.toRadians(pitch);
        return new Vector3f(-point.x,
                anchorY - (float) (point.y * Math.cos(angle) - point.z * Math.sin(angle)),
                (float) (point.y * Math.sin(angle) + point.z * Math.cos(angle)));
    }

    private static void assertVector(Vector3f expected, Vector3f actual) {
        assertEquals(expected.x, actual.x, 1E-5f, "local X");
        assertEquals(expected.y, actual.y, 1E-5f, "local Y");
        assertEquals(expected.z, actual.z, 1E-5f, "local Z");
    }
}
