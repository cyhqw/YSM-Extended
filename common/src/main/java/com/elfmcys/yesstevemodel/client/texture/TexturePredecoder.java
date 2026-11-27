package com.elfmcys.yesstevemodel.client.texture;

import com.mojang.blaze3d.platform.NativeImage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.ref.Cleaner;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Decode workers own no GPU state. Reservations cover queued, decoding and ready images. */
final class TexturePredecoder {
    static final long MAX_BYTES = Math.min(128L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 16);
    private static final int MAX_REQUESTS = 128;
    private static final int DECODER_THREADS = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
    private static final Cleaner CLEANER = Cleaner.create();
    private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(DECODER_THREADS, DECODER_THREADS, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(MAX_REQUESTS), task -> {
                Thread thread = new Thread(task, "YSM Texture Decoder");
                thread.setDaemon(true);
                return thread;
            });
    private static long reservedBytes;
    private static int requests;

    static State state(Object owner, byte[] data) {
        State state = new State(data);
        // The cleanup action holds the state, never the texture owner.
        CLEANER.register(owner, state);
        return state;
    }

    static State state(Object owner, TextureSource source) {
        State state = new State(source.data, source.estimatedBytes(), EXECUTOR::execute, ignored -> source.decode());
        CLEANER.register(owner, state);
        return state;
    }

    private static synchronized boolean reserve(long bytes) {
        if (bytes <= 0 || bytes > MAX_BYTES - reservedBytes || requests >= MAX_REQUESTS) return false;
        reservedBytes += bytes;
        requests++;
        return true;
    }

    private static synchronized void release(long bytes) {
        reservedBytes -= bytes;
        requests--;
    }

    static synchronized long reservedBytes() { return reservedBytes; }

    @FunctionalInterface
    interface Decoder { NativeImage read(byte[] data) throws IOException; }

    private static NativeImage decode(byte[] data) throws IOException {
        return NativeImage.read(new ByteArrayInputStream(data));
    }

    /** Unknown formats keep the existing synchronous reader; PNG dimensions bound allocation up front. */
    static long pngBytes(byte[] data) {
        if (data.length < 33 || readInt(data, 0) != 0x89504e47 || readInt(data, 4) != 0x0d0a1a0a
                || readInt(data, 8) != 13 || readInt(data, 12) != 0x49484452) return -1;
        int width = readInt(data, 16), height = readInt(data, 20);
        if (width <= 0 || height <= 0) return -1;
        long pixels = (long) width * height;
        return pixels <= Long.MAX_VALUE / 4 ? pixels * 4 : -1;
    }

    private static int readInt(byte[] data, int offset) {
        return (data[offset] & 255) << 24 | (data[offset + 1] & 255) << 16
                | (data[offset + 2] & 255) << 8 | data[offset + 3] & 255;
    }

    static final class State implements Runnable {
        private final byte[] data;
        private final long expectedBytes;
        private final Consumer<Runnable> submit;
        private final Decoder decoder;
        private Request request;
        private Image ready;

        State(byte[] data) { this(data, EXECUTOR::execute, TexturePredecoder::decode); }

        State(byte[] data, Consumer<Runnable> submit, Decoder decoder) {
            this(data, pngBytes(data), submit, decoder);
        }

        State(byte[] data, long expectedBytes, Consumer<Runnable> submit, Decoder decoder) {
            this.data = data;
            this.expectedBytes = expectedBytes;
            this.submit = submit;
            this.decoder = decoder;
        }

        synchronized void prepare() {
            if (request != null || ready != null) return;
            long bytes = expectedBytes;
            if (!reserve(bytes)) return;
            Request next = new Request(data, bytes, decoder);
            request = next;
            try {
                submit.accept(next);
            } catch (RejectedExecutionException rejected) {
                request = null;
                next.cancel();
            }
        }

        synchronized boolean pending() { return request != null && request.pending(); }

        Image takeOrRead() throws IOException {
            Request previous;
            synchronized (this) {
                if (ready != null) {
                    Image result = ready;
                    ready = null;
                    return result;
                }
                previous = request;
                request = null;
            }
            Image prepared = previous == null ? null : previous.takeOrRead();
            if (prepared != null) return prepared;
            long started = System.nanoTime();
            NativeImage decoded = decoder.read(data);
            return new Image(decoded, 0, System.nanoTime() - started);
        }

        /** Successful admission transfers the caller's existing pixels, not another decode. */
        synchronized boolean retain(Image image) {
            if (request != null || ready != null || !image.reserve()) return false;
            ready = image;
            return true;
        }

        @Override
        public synchronized void run() {
            if (ready != null) {
                ready.close();
                ready = null;
            }
            if (request != null) {
                request.cancel();
                request = null;
            }
        }
    }

    static final class Image implements AutoCloseable {
        final NativeImage image;
        final long decodeNanos;
        private long reservation;
        private boolean closed;

        Image(NativeImage image, long reservation) {
            this(image, reservation, 0);
        }

        Image(NativeImage image, long reservation, long decodeNanos) {
            this.image = image;
            this.reservation = reservation;
            this.decodeNanos = decodeNanos;
        }

        private boolean reserve() {
            if (closed) return false;
            if (reservation != 0) return true;
            long bytes = (long) image.getWidth() * image.getHeight() * 4;
            if (!TexturePredecoder.reserve(bytes)) return false;
            reservation = bytes;
            return true;
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            try {
                image.close();
            } finally {
                if (reservation != 0) {
                    release(reservation);
                    reservation = 0;
                }
            }
        }
    }

    private static final class Request implements Runnable {
        private final byte[] data;
        private final long bytes;
        private final Decoder decoder;
        private boolean started, finished, cancelled, ownsReservation = true;
        private NativeImage ready;
        private IOException failure;
        private long decodeNanos;

        Request(byte[] data, long bytes, Decoder decoder) {
            this.data = data;
            this.bytes = bytes;
            this.decoder = decoder;
        }

        @Override
        public void run() {
            synchronized (this) {
                if (cancelled || started) return;
                started = true;
            }
            NativeImage decoded = null;
            IOException error = null;
            long startedAt = System.nanoTime();
            try {
                decoded = decoder.read(data);
                if ((long) decoded.getWidth() * decoded.getHeight() * 4 != bytes) {
                    throw new IOException("Decoded texture size disagrees with its dimensions");
                }
            } catch (IOException | RuntimeException exception) {
                error = exception instanceof IOException io ? io : new IOException("Texture decode failed", exception);
            } finally {
                synchronized (this) {
                    decodeNanos = System.nanoTime() - startedAt;
                    finished = true;
                    failure = error;
                    if (cancelled || error != null || decoded == null) {
                        try {
                            if (decoded != null) decoded.close();
                        } finally {
                            releaseReservation();
                        }
                    } else {
                        ready = decoded;
                    }
                    notifyAll();
                }
            }
        }

        synchronized boolean pending() { return !finished && !cancelled; }

        Image takeOrRead() throws IOException {
            // A queued decode can run here; an already running worker is reused instead of cancelled and repeated.
            EXECUTOR.remove(this);
            run();
            synchronized (this) {
                while (!finished && !cancelled) {
                    try {
                        wait();
                    } catch (InterruptedException error) {
                        cancel();
                        Thread.currentThread().interrupt();
                        throw new IOException("Interrupted while decoding model texture", error);
                    }
                }
                return takeCompleted();
            }
        }

        private Image takeCompleted() throws IOException {
            if (failure != null) throw failure;
            if (ready != null) {
                Image result = new Image(ready, bytes, decodeNanos);
                ready = null;
                ownsReservation = false; // Upload now owns both the pixels and their reservation.
                cancelled = true;
                return result;
            }
            cancel();
            return null;
        }

        synchronized void cancel() {
            cancelled = true;
            if (ready != null) {
                try {
                    ready.close();
                } finally {
                    ready = null;
                    releaseReservation();
                }
            } else if (!started || finished) {
                EXECUTOR.remove(this);
                releaseReservation();
            }
            // A running decoder releases its reservation and pixels on completion.
            notifyAll();
        }

        private void releaseReservation() {
            if (ownsReservation) {
                ownsReservation = false;
                release(bytes);
            }
        }
    }
}
