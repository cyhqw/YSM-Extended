package com.elfmcys.yesstevemodel.gpu;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BlurRenderStateTest {
    @Test
    void extractionOwnsAnImmutableRegionListAndPoseSnapshot() {
        var regions = new ArrayList<BlurStack.Region>();
        var region = rectangle(0x80402010);
        regions.add(region);
        var pose = new Matrix3x2f().translation(30, 40).scale(2, 3);
        var clip = new ScreenRectangle(3, 4, 5, 6);
        var state = new BlurRenderState(regions, pose, clip, 0.5f, 320, 180);
        regions.clear();
        pose.identity();

        var data = uniform(state, region);

        assertEquals(List.of(region), state.regions());
        assertThrows(UnsupportedOperationException.class, () -> state.regions().clear());
        assertSame(clip, state.clip());
        assertArrayEquals(new float[]{2, 0, 30, 0}, vector(data, 0));
        assertArrayEquals(new float[]{0, 3, 40, 0}, vector(data, 1));
        assertArrayEquals(new float[]{10, 20, 40, 50}, vector(data, 2));
        assertArrayEquals(new float[]{64 / 255f, 32 / 255f, 16 / 255f, 128 / 255f * 0.5f}, vector(data, 3));
        assertArrayEquals(new float[]{0, 4, 12, 6}, vector(data, 4));
    }

    @Test
    void pieUniformPreservesAnglesRadiiAndBlurRadiusFloor() {
        var region = new BlurStack.Region(true, -1, 9, 42, 42, 0,
                20, 30, 5, 20, 0.5f, 3, 0, 0xFFFFFFFF);
        var state = new BlurRenderState(List.of(region), new Matrix3x2f(), null, 1, 320, 180);

        var data = uniform(state, region);

        assertArrayEquals(new float[]{1, 0, 1, 6}, vector(data, 4));
        assertArrayEquals(new float[]{20, 30, 5, 20}, vector(data, 5));
        assertArrayEquals(new float[]{0.5f, 3, 1, 0}, vector(data, 6));
    }

    @Test
    void clippedBlurStillHasARealOrderingMarker() {
        var state = new BlurRenderState(List.of(rectangle(0xFFFFFFFF)), new Matrix3x2f(),
                new ScreenRectangle(1000, 1000, 0, 0), 1, 320, 180);
        assertEquals(new ScreenRectangle(0, 0, 320, 180), state.bounds());
        assertNull(state.scissorArea());
        var vertices = mock(VertexConsumer.class, RETURNS_SELF);

        state.buildVertices(vertices);

        verify(vertices, times(4)).addVertex(anyFloat(), anyFloat(), eq(0f));
        verify(vertices, times(4)).setColor(0);
    }

    @Test
    void flushStrataPreventSortingFromMovingGeometryAcrossEitherCapture() {
        var gui = new GuiRenderState();
        var background = element();
        var middle = element();
        var foreground = element();
        var first = new BlurRenderState(List.of(rectangle(0xFFFFFFFF)), new Matrix3x2f(), null, 1, 320, 180);
        var second = new BlurRenderState(List.of(rectangle(0xFFFF0000)), new Matrix3x2f(), null, 1, 320, 180);
        gui.addGuiElement(background);
        BlurStack.enqueue(gui, first);
        gui.addGuiElement(middle);
        BlurStack.enqueue(gui, second);
        gui.addGuiElement(foreground);
        var expected = List.of(background, first, middle, second, foreground);
        gui.sortElements((left, right) -> Integer.compare(expected.indexOf(right), expected.indexOf(left)));
        var actual = new ArrayList<GuiElementRenderState>();

        gui.forEachElement(actual::add, GuiRenderState.TraverseRange.ALL);

        assertEquals(expected, actual);
    }

    private static GuiElementRenderState element() {
        var state = mock(GuiElementRenderState.class);
        when(state.bounds()).thenReturn(new ScreenRectangle(0, 0, 10, 10));
        return state;
    }

    private static BlurStack.Region rectangle(int tint) {
        return new BlurStack.Region(false, 10, 20, 40, 50, 4, 0, 0, 0, 0, 0, 0, 12, tint);
    }

    private static ByteBuffer uniform(BlurRenderState state, BlurStack.Region region) {
        var data = ByteBuffer.allocate(BlurRenderState.UNIFORM_BYTES).order(ByteOrder.nativeOrder());
        state.writeUniform(data, region);
        assertEquals(112, data.position());
        return data.flip();
    }

    private static float[] vector(ByteBuffer data, int index) {
        int offset = index * 16;
        return new float[]{data.getFloat(offset), data.getFloat(offset + 4),
                data.getFloat(offset + 8), data.getFloat(offset + 12)};
    }
}
