package com.elfmcys.yesstevemodel.client.texture;

import com.mojang.blaze3d.platform.NativeImage;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TexturePredecoderTest {
    @Test
    void batchRequestsDecodeConcurrentlyAndConsumptionDoesNotRepeatWork() throws Exception {
        long initial = TexturePredecoder.reservedBytes();
        var entered = new CountDownLatch(2);
        var finish = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        NativeImage first = image(), second = image();
        var executor = Executors.newFixedThreadPool(2);
        TexturePredecoder.Decoder decoder = bytes -> {
            NativeImage result = calls.getAndIncrement() == 0 ? first : second;
            entered.countDown();
            try {
                if (!finish.await(5, TimeUnit.SECONDS)) throw new IOException("Decode was not released");
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IOException(error);
            }
            return result;
        };
        var a = new TexturePredecoder.State(png(2, 3), executor::execute, decoder);
        var b = new TexturePredecoder.State(png(2, 3), executor::execute, decoder);
        try {
            a.prepare();
            b.prepare();
            assertTrue(entered.await(5, TimeUnit.SECONDS), "Both workers must start before either is consumed");
            assertEquals(initial + 48, TexturePredecoder.reservedBytes());
            finish.countDown();
            try (var pixelsA = a.takeOrRead(); var pixelsB = b.takeOrRead()) {
                assertNotSame(pixelsA.image, pixelsB.image);
                assertEquals(2, calls.get());
            }
        } finally {
            finish.countDown();
            a.run();
            b.run();
            executor.shutdown();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
        verify(first).close();
        verify(second).close();
        assertEquals(initial, TexturePredecoder.reservedBytes());
    }

    @Test
    void releasingAnalysisOnlyPixelsAdmitsTheNextRequestWithoutGrowingTheBudget() throws Exception {
        long initial = TexturePredecoder.reservedBytes();
        var queue = new ArrayDeque<Runnable>();
        long bytes = (TexturePredecoder.MAX_BYTES - initial) / 4 * 4;
        NativeImage large = image();
        when(large.getWidth()).thenReturn((int) (bytes / 4));
        when(large.getHeight()).thenReturn(1);
        var full = new TexturePredecoder.State(new byte[0], bytes, queue::add, ignored -> large);
        var next = new TexturePredecoder.State(png(2, 3), queue::add, ignored -> image());
        try {
            full.prepare();
            next.prepare();
            assertEquals(1, queue.size());
            assertTrue(TexturePredecoder.reservedBytes() <= TexturePredecoder.MAX_BYTES);
            queue.remove().run();
            try (var pixels = full.takeOrRead()) {
                assertSame(large, pixels.image);
                next.prepare();
                assertTrue(queue.isEmpty());
            }
            next.prepare();
            assertEquals(1, queue.size());
        } finally {
            full.run();
            next.run();
        }
        verify(large).close();
        assertEquals(initial, TexturePredecoder.reservedBytes());
    }

    @Test
    void analysisPixelsTransferToUploadWithoutAnotherDecode() throws Exception {
        long initial = TexturePredecoder.reservedBytes();
        var queue = new ArrayDeque<Runnable>();
        AtomicInteger calls = new AtomicInteger();
        NativeImage image = image();
        var state = new TexturePredecoder.State(png(2, 3), queue::add, bytes -> {
            calls.incrementAndGet();
            return image;
        });
        TexturePredecoder.Image analyzed = state.takeOrRead();
        assertTrue(state.retain(analyzed));
        state.prepare();
        assertTrue(queue.isEmpty());
        assertEquals(initial + 24, TexturePredecoder.reservedBytes());
        TexturePredecoder.Image uploaded = state.takeOrRead();
        assertSame(analyzed, uploaded);
        assertEquals(1, calls.get());
        state.run();
        verify(image, never()).close();
        uploaded.close();
        uploaded.close();
        verify(image).close();
        assertEquals(initial, TexturePredecoder.reservedBytes());
    }

    @Test
    void declinedAnalysisPixelsStayCallerOwnedAndDoNotConsumeBudget() {
        long initial = TexturePredecoder.reservedBytes();
        NativeImage image = image();
        when(image.getWidth()).thenReturn((int) (TexturePredecoder.MAX_BYTES / 4 + 1));
        when(image.getHeight()).thenReturn(1);
        var state = new TexturePredecoder.State(png(2, 3), ignored -> fail("Unexpected decode"), bytes -> image);
        TexturePredecoder.Image analyzed = new TexturePredecoder.Image(image, 0);
        assertFalse(state.retain(analyzed));
        state.run();
        verify(image, never()).close();
        assertEquals(initial, TexturePredecoder.reservedBytes());
        analyzed.close();
        verify(image).close();
    }

    @Test
    void demandCompletesQueuedDecodeWithoutRepeatingWorkerWork() throws Exception {
        long initial = TexturePredecoder.reservedBytes();
        var queue = new ArrayDeque<Runnable>();
        AtomicInteger calls = new AtomicInteger();
        NativeImage image = image();
        var state = new TexturePredecoder.State(png(2, 3), queue::add, bytes -> {
            calls.incrementAndGet();
            return image;
        });
        state.prepare();
        try (TexturePredecoder.Image uploaded = state.takeOrRead()) {
            queue.remove().run();
            assertSame(image, uploaded.image);
            assertEquals(1, calls.get());
        }
        assertEquals(initial, TexturePredecoder.reservedBytes());
        verify(image).close();
    }

    @Test
    void uploadTakesSoleOwnershipAndCancellationCannotCloseItsPixels() throws Exception {
        long initial = TexturePredecoder.reservedBytes();
        var queue = new ArrayDeque<Runnable>();
        NativeImage image = image();
        var state = new TexturePredecoder.State(png(2, 3), queue::add, bytes -> image);
        state.prepare();
        state.prepare();
        assertEquals(1, queue.size());
        assertTrue(state.pending());
        queue.remove().run();
        assertFalse(state.pending());
        TexturePredecoder.Image uploaded = state.takeOrRead();
        state.run();
        verify(image, never()).close();
        assertEquals(initial + 24, TexturePredecoder.reservedBytes());
        uploaded.close();
        uploaded.close();
        verify(image).close();
        assertEquals(initial, TexturePredecoder.reservedBytes());
    }

    @Test
    void cancelledQueuedAndInFlightDecodesReleaseTheirReservationsAndNeverPublishPixels() {
        long initial = TexturePredecoder.reservedBytes();
        var queue = new ArrayDeque<Runnable>();
        AtomicInteger calls = new AtomicInteger();
        var queued = new TexturePredecoder.State(png(2, 3), queue::add, bytes -> { calls.incrementAndGet(); return image(); });
        queued.prepare();
        queued.run();
        queue.remove().run();
        assertEquals(0, calls.get());
        assertEquals(initial, TexturePredecoder.reservedBytes());

        NativeImage image = image();
        var owner = new AtomicReference<TexturePredecoder.State>();
        var running = new TexturePredecoder.State(png(2, 3), queue::add, bytes -> {
            owner.get().run(); // Deterministic cancellation after the worker starts, before decode completes.
            return image;
        });
        owner.set(running);
        running.prepare();
        queue.remove().run();
        verify(image).close();
        assertEquals(initial, TexturePredecoder.reservedBytes());
        assertFalse(running.pending());
    }

    @Test
    void malformedOversizedAndFailedImagesDoNotRetainDecodeBudget() {
        long initial = TexturePredecoder.reservedBytes();
        var queue = new ArrayDeque<Runnable>();
        var tooLarge = new TexturePredecoder.State(png(Integer.MAX_VALUE, Integer.MAX_VALUE), queue::add, bytes -> image());
        tooLarge.prepare();
        assertTrue(queue.isEmpty());
        assertEquals(-1, TexturePredecoder.pngBytes(new byte[33]));
        var failed = new TexturePredecoder.State(png(2, 3), queue::add, bytes -> { throw new IOException("broken png"); });
        failed.prepare();
        queue.remove().run();
        assertThrows(IOException.class, failed::takeOrRead);
        failed.run();
        assertEquals(initial, TexturePredecoder.reservedBytes());
    }

    private static NativeImage image() {
        NativeImage image = mock(NativeImage.class);
        when(image.getWidth()).thenReturn(2);
        when(image.getHeight()).thenReturn(3);
        return image;
    }

    private static byte[] png(int width, int height) {
        return ByteBuffer.allocate(33).putInt(0x89504e47).putInt(0x0d0a1a0a)
                .putInt(13).putInt(0x49484452).putInt(width).putInt(height).array();
    }
}
