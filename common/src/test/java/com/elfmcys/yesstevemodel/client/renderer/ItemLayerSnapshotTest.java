package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.client.renderer.state.ItemLayerSnapshot;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class ItemLayerSnapshotTest {
    @Test
    void submissionUsesTheCapturedTransformAndRestoresTheWorldPose() {
        Matrix4f locator = new Matrix4f().translation(1, 2, 3);
        ItemStackRenderState item = mock(ItemStackRenderState.class);
        ItemLayerSnapshot snapshot = new ItemLayerSnapshot(locator, item);
        locator.translation(40, 50, 60);
        SubmitNodeCollector nodes = mock(SubmitNodeCollector.class);
        PoseStack pose = new PoseStack();
        pose.translate(10, 20, 30);
        doAnswer(invocation -> {
            assertEquals(11, pose.last().pose().m30(), 0.0001f);
            assertEquals(22, pose.last().pose().m31(), 0.0001f);
            assertEquals(33, pose.last().pose().m32(), 0.0001f);
            return null;
        }).when(item).submit(pose, nodes, 15728880, OverlayTexture.NO_OVERLAY, 0x123456);

        snapshot.submit(pose, nodes, 15728880, 0x123456);

        verify(item).submit(pose, nodes, 15728880, OverlayTexture.NO_OVERLAY, 0x123456);
        assertEquals(10, pose.last().pose().m30(), 0.0001f);
        assertEquals(20, pose.last().pose().m31(), 0.0001f);
        assertEquals(30, pose.last().pose().m32(), 0.0001f);
        assertTrue(pose.isEmpty());
    }

    @Test
    void failedItemSubmissionRestoresTheCallerPose() {
        ItemStackRenderState item = mock(ItemStackRenderState.class);
        ItemLayerSnapshot snapshot = new ItemLayerSnapshot(new Matrix4f().translation(1, 2, 3), item);
        SubmitNodeCollector nodes = mock(SubmitNodeCollector.class);
        PoseStack pose = new PoseStack();
        pose.translate(10, 20, 30);
        Matrix4f original = new Matrix4f(pose.last().pose());
        doThrow(new IllegalStateException("item submission")).when(item)
                .submit(pose, nodes, 15, OverlayTexture.NO_OVERLAY, 0);

        assertThrows(IllegalStateException.class, () -> snapshot.submit(pose, nodes, 15, 0));

        assertEquals(original, pose.last().pose());
        assertTrue(pose.isEmpty());
    }
}
