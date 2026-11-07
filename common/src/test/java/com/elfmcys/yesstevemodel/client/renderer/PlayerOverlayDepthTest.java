package com.elfmcys.yesstevemodel.client.renderer;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Extraction flags are scoped; deferred pictures retain distinct targets until GUI consumption. */
class PlayerOverlayDepthTest {
    @Test
    void extractionScopeRestoresAllPreviousFlagCombinationsAndReturnsTheActionResult() {
        Modes initial = Modes.capture();
        Object result = new Object();
        try {
            for (int originalMask = 0; originalMask < 8; originalMask++) {
                Modes original = Modes.of(originalMask);
                original.apply();
                for (int requestedMask = 0; requestedMask < 8; requestedMask++) {
                    Modes requested = Modes.of(requestedMask);
                    int[] calls = {0};
                    assertSame(result, ModelPreviewRenderer.withModes(requested.preview, requested.extra,
                            requested.firstPerson, () -> {
                                requested.assertCurrent();
                                calls[0]++;
                                return result;
                            }));
                    assertEquals(1, calls[0]);
                    original.assertCurrent();
                }
            }
        } finally {
            initial.apply();
        }
    }

    @Test
    void failedExtractionRestoresPreviousFlagsAndPreservesTheOriginalFailure() {
        Modes initial = Modes.capture();
        try {
            for (int originalMask = 0; originalMask < 8; originalMask++) {
                Modes original = Modes.of(originalMask);
                original.apply();
                Modes requested = Modes.of(originalMask ^ 7);
                IllegalStateException failure = new IllegalStateException("extraction failure");
                assertSame(failure, assertThrows(IllegalStateException.class, () ->
                        ModelPreviewRenderer.withModes(requested.preview, requested.extra,
                                requested.firstPerson, () -> {
                                    requested.assertCurrent();
                                    throw failure;
                                })));
                original.assertCurrent();
            }
        } finally {
            initial.apply();
        }
    }

    @Test
    void nestedPaperdollAndPreviewScopesRestoreTheOuterScopeEvenWhenTheInnerFails() {
        Modes initial = Modes.capture();
        Modes outer = new Modes(false, true, false);
        Modes inner = new Modes(true, false, true);
        try {
            for (int originalMask = 0; originalMask < 8; originalMask++) {
                Modes original = Modes.of(originalMask);
                original.apply();
                ModelPreviewRenderer.withModes(outer.preview, outer.extra, outer.firstPerson, () -> {
                    outer.assertCurrent();
                    assertNull(ModelPreviewRenderer.withModes(inner.preview, inner.extra, inner.firstPerson, () -> {
                        inner.assertCurrent();
                        return null;
                    }));
                    outer.assertCurrent();
                    assertThrows(IllegalArgumentException.class, () ->
                            ModelPreviewRenderer.withModes(inner.preview, inner.extra, inner.firstPerson, () -> {
                                inner.assertCurrent();
                                throw new IllegalArgumentException("nested failure");
                            }));
                    outer.assertCurrent();
                    return null;
                });
                original.assertCurrent();
            }
        } finally {
            initial.apply();
        }
    }

    @Test
    void eachPictureInTheSameFrameGetsADifferentSlot() {
        List<Object> created = new ArrayList<>(), closed = new ArrayList<>();
        try (PreviewSlotPool<Object> pool = pool(created, closed)) {
            pool.beginFrame();
            Object first = pool.acquire(), second = pool.acquire(), third = pool.acquire();
            assertNotSame(first, second);
            assertNotSame(second, third);
            assertNotSame(first, third);
            assertEquals(List.of(first, second, third), created);
            assertTrue(closed.isEmpty());
            pool.finishFrame();
            assertTrue(closed.isEmpty(), "All prepared textures remain alive through this frame");
        }
        assertEquals(3, closed.size());
        assertTrue(closed.containsAll(created));
    }

    @Test
    void nextFrameReusesSlotsButTrimsUnusedOnesOnlyAtFrameFinish() {
        List<Object> created = new ArrayList<>(), closed = new ArrayList<>();
        try (PreviewSlotPool<Object> pool = pool(created, closed)) {
            pool.beginFrame();
            Object first = pool.acquire(), second = pool.acquire(), third = pool.acquire();
            pool.finishFrame();
            pool.beginFrame();
            assertSame(first, pool.acquire());
            assertSame(second, pool.acquire());
            assertEquals(3, created.size());
            assertTrue(closed.isEmpty(), "Beginning extraction must not close old targets");
            pool.finishFrame();
            assertEquals(List.of(third), closed);

            pool.beginFrame();
            assertSame(first, pool.acquire());
            assertSame(second, pool.acquire());
            Object replacement = pool.acquire();
            assertNotSame(third, replacement);
            assertEquals(4, created.size());
            pool.finishFrame();
            assertEquals(List.of(third), closed);
        }
        assertEquals(4, closed.size());
        for (Object slot : created) assertEquals(1, closed.stream().filter(value -> value == slot).count());
    }

    @Test
    void aFrameWithoutPreviewsClosesEveryOldTextureAndCloseIsIdempotent() {
        List<Object> created = new ArrayList<>(), closed = new ArrayList<>();
        PreviewSlotPool<Object> pool = pool(created, closed);
        pool.beginFrame();
        pool.acquire();
        pool.acquire();
        pool.finishFrame();
        pool.beginFrame();
        assertTrue(closed.isEmpty());
        pool.finishFrame();
        assertEquals(2, closed.size());
        assertTrue(closed.containsAll(created));
        pool.close();
        pool.close();
        assertEquals(2, closed.size());
    }

    @Test
    void closeAlsoReleasesAnUnfinishedFrame() {
        List<Object> created = new ArrayList<>(), closed = new ArrayList<>();
        PreviewSlotPool<Object> pool = pool(created, closed);
        pool.beginFrame();
        Object slot = pool.acquire();
        pool.close();
        assertEquals(List.of(slot), closed);
        pool.close();
        assertEquals(List.of(slot), closed);
    }

    private static PreviewSlotPool<Object> pool(List<Object> created, List<Object> closed) {
        return new PreviewSlotPool<>(() -> {
            Object slot = new Object();
            created.add(slot);
            return slot;
        }, closed::add);
    }

    private record Modes(boolean preview, boolean extra, boolean firstPerson) {
        static Modes capture() {
            return new Modes(ModelPreviewRenderer.isPreview(), ModelPreviewRenderer.isExtraPlayer(),
                    ModelPreviewRenderer.isFirstPerson());
        }

        static Modes of(int mask) {
            return new Modes((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0);
        }

        void apply() {
            ModelPreviewRenderer.setPreviewMode(preview);
            ModelPreviewRenderer.setExtraPlayerMode(extra);
            ModelPreviewRenderer.setFirstPersonMode(firstPerson);
        }

        void assertCurrent() {
            assertEquals(this, capture(), "preview, extra-player and first-person extraction flags");
        }
    }
}
