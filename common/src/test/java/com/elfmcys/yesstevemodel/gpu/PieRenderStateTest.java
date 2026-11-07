package com.elfmcys.yesstevemodel.gpu;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PieRenderStateTest {
    @Test
    void poseAndClippingSurviveLaterExtractionChanges() {
        var pose = new Matrix3x2f().translation(30, 40);
        var scissor = new ScreenRectangle(32, 40, 4, 20);
        var state = new PieRenderState(pose, scissor, 0, 0, 2, 10, 0, Pie.tau, 0xFFFFFFFF, 1);
        var expectedPose = new Matrix3x2f(pose);
        pose.translate(200, 300).scale(3);

        assertEquals(new ScreenRectangle(32, 40, 4, 10), state.bounds());
        assertSame(scissor, state.scissorArea());
        var vertices = mock(VertexConsumer.class, RETURNS_SELF);
        state.buildVertices(vertices);
        var usedPoses = ArgumentCaptor.forClass(Matrix3x2fc.class);
        verify(vertices, atLeastOnce()).addVertexWith2DPose(usedPoses.capture(), anyFloat(), anyFloat());
        assertTrue(usedPoses.getAllValues().stream().allMatch(p -> expectedPose.equals(p, 0)));
    }

    @Test
    void completelyClippedAndTransparentElementsHaveNoBounds() {
        var clip = new ScreenRectangle(100, 100, 5, 5);
        assertNull(new PieRenderState(new Matrix3x2f(), clip, 0, 0, 0, 10, 0, Pie.tau, 0xFFFFFFFF, 1).bounds());
        assertNull(new PieRenderState(new Matrix3x2f(), null, 0, 0, 0, 10, 0, Pie.tau, 0x00FFFFFF, 1).bounds());
    }

    @Test
    void nativeGuiLayeringRetainsOverlappingDrawOrderAndIndependentColors() {
        var first = new PieRenderState(new Matrix3x2f(), null, 0, 0, 2, 10, 0, Pie.tau, 0xFFFF0000, 1);
        var second = new PieRenderState(new Matrix3x2f(), null, 0, 0, 0, 10, 0, Pie.tau, 0xFF00FF00, 1);
        var gui = new GuiRenderState();
        gui.addGuiElement(first);
        gui.addGuiElement(second);
        gui.sortElements((left, right) -> left == second ? -1 : 1);
        var ordered = new ArrayList<GuiElementRenderState>();
        gui.forEachElement(ordered::add, GuiRenderState.TraverseRange.ALL);
        assertEquals(List.of(first, second), ordered);

        var firstVertices = mock(VertexConsumer.class, RETURNS_SELF);
        var secondVertices = mock(VertexConsumer.class, RETURNS_SELF);
        second.buildVertices(secondVertices);
        first.buildVertices(firstVertices);
        verify(firstVertices, atLeastOnce()).setColor(0xFFFF0000);
        verify(secondVertices, atLeastOnce()).setColor(0xFF00FF00);
    }
}
