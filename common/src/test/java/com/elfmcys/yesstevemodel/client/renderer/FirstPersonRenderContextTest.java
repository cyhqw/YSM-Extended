package com.elfmcys.yesstevemodel.client.renderer;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class FirstPersonRenderContextTest {
    @Test
    void nestedPassRestoresOuterContextAfterAnExceptionAndCopiesProjection() {
        assertNull(FirstPersonRenderContext.current());
        LocalPlayer player = mock(LocalPlayer.class);
        SubmitNodeCollector nodes = mock(SubmitNodeCollector.class);
        Matrix4f source = new Matrix4f().translation(2, 3, 4);
        Matrix4f expected = new Matrix4f(source);
        FirstPersonRenderContext.beginFrame();
        long firstFrame;
        try (var outer = FirstPersonRenderContext.open(player, .25f, nodes, source, true, 1.5f, .4f)) {
            firstFrame = outer.frame();
            source.identity();
            assertTrue(expected.equals(outer.projection(), 0));
            assertSame(outer, FirstPersonRenderContext.current());
            assertSame(player, outer.player());
            assertSame(nodes, outer.nodes());
            assertEquals(.25f, outer.partialTick());
            assertEquals(1.5f, outer.walkDistance());
            assertEquals(.4f, outer.bob());
            assertTrue(outer.bobView());
            outer.markBackgroundSubmitted();
            assertThrows(IllegalStateException.class, () -> {
                try (var inner = FirstPersonRenderContext.open(player, .75f, nodes, source, false, 0, 0)) {
                    assertSame(inner, FirstPersonRenderContext.current());
                    assertEquals(outer.frame(), inner.frame());
                    assertFalse(inner.backgroundSubmitted(), "each draw pass has independent background state");
                    throw new IllegalStateException("draw failure");
                }
            });
            assertSame(outer, FirstPersonRenderContext.current());
            assertTrue(outer.backgroundSubmitted());
        }
        assertNull(FirstPersonRenderContext.current());
        FirstPersonRenderContext.beginFrame();
        try (var next = FirstPersonRenderContext.open(player, 0, nodes, source, false, 0, 0)) {
            assertEquals(firstFrame + 1, next.frame());
            assertFalse(next.backgroundSubmitted());
        }
        assertNull(FirstPersonRenderContext.current());
    }
}
