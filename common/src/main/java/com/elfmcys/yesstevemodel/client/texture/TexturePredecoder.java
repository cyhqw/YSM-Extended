package com.elfmcys.yesstevemodel.client.texture;

import com.mojang.blaze3d.platform.NativeImage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.ref.Cleaner;
import java.util.LinkedHashSet;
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
    private static final int PRELOAD = Integer.MAX_VALUE;
    // One monitor protects queue membership, image ownership and reservation accounting. No decoder
    // or user-supplied executor runs under this lock. Neither collection keeps the texture owner alive.
    private static final Object LOCK = new Object();
    private static final LinkedHashSet<State> WAITING = new LinkedHashSet<>();
    private static final LinkedHashSet<State> IDLE = new LinkedHashSet<>();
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

    private static boolean reserve(long bytes) {
        if (bytes <= 0 || bytes > MAX_BYTES - reservedBytes || requests >= MAX_REQUESTS) return false;
        reservedBytes += bytes;
        requests++;
        return true;
    }

    private static void release(long bytes) {
        reservedBytes -= bytes;
        requests--;
    }

    static long reservedBytes() {
        synchronized (LOCK) { return reservedBytes; }
    }

    private static boolean makeRoom(int priority) {
        if (WAITING.size() < MAX_REQUESTS) return true;
        if (priority == PRELOAD) return false;
        State victim = null;
        for (State candidate : WAITING) {
            if (candidate.priority > priority && (victim == null || candidate.priority >= victim.priority)) {
                victim = candidate;
            }
        }
        if (victim == null) return false;
        WAITING.remove(victim);
        victim.retry = victim.priority != PRELOAD;
        return true;
    }

    private static Request admit() {
        synchronized (LOCK) {
            if (WAITING.isEmpty()) return null;
            State next = WAITING.getFirst();
            for (State candidate : WAITING) {
                if (candidate.priority < next.priority) next = candidate;
            }
            // A visible upload must be able to progress even if unused preloads hold the whole budget.
            while (!reserve(next.expectedBytes)) {
                if (next.priority == PRELOAD || IDLE.isEmpty()) return null;
                IDLE.removeFirst().discardLocked();
            }
            WAITING.remove(next);
            next.request = new Request(next);
            return next.request;
        }
    }

    private static void dispatch() {
        for (Request next; (next = admit()) != null; ) {
            try {
                next.state.submit.accept(next);
            } catch (RuntimeException | Error failure) {
                synchronized (LOCK) {
                    if (next.state.request == next) next.state.discardLocked();
                }
                if (!(failure instanceof RejectedExecutionException)) throw failure;
            }
        }
    }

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
        private int priority = PRELOAD;
        private boolean retry;
        private long generation;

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

        void prepare() { prepare(PRELOAD); }

        void prepare(int requestedPriority) {
            if (expectedBytes <= 0 || expectedBytes > MAX_BYTES) return;
            synchronized (LOCK) {
                if (requestedPriority < priority) {
                    priority = requestedPriority;
                    IDLE.remove(this);
                }
                if (request != null || ready != null) return;
                if (!WAITING.contains(this)) {
                    if (!makeRoom(priority)) {
                        retry = priority != PRELOAD;
                        return;
                    }
                    retry = false;
                    WAITING.add(this);
                }
            }
            dispatch();
        }

        boolean pending() {
            synchronized (LOCK) {
                if (!retry) return WAITING.contains(this) || request != null && !request.finished;
                if (WAITING.size() == MAX_REQUESTS) return true;
                WAITING.add(this);
                retry = false;
            }
            dispatch();
            return true;
        }

        Image takeOrRead() throws IOException {
            Request previous;
            long ticket;
            boolean waiting;
            synchronized (LOCK) {
                waiting = WAITING.remove(this);
                IDLE.remove(this);
                priority = PRELOAD;
                retry = false;
                ticket = generation;
                if (ready != null) {
                    Image result = ready;
                    ready = null;
                    return result;
                }
                previous = request;
                request = null;
            }
            // A model worker may consume an unadmitted analysis request directly. The upload queue
            // polls pending() first, leaving the render thread free to process already prepared images.
            if (waiting) dispatch();
            Image image = previous == null ? null : previous.takeOrRead();
            if (image == null) {
                long started = System.nanoTime();
                image = new Image(decoder.read(data), 0, System.nanoTime() - started);
            }
            image.generation = ticket;
            return image;
        }

        /** Successful admission transfers the caller's existing pixels, not another decode. */
        boolean retain(Image image) {
            synchronized (LOCK) {
                if (image.generation != generation || request != null || ready != null || WAITING.contains(this)
                        || !image.reserve()) return false;
                ready = image;
                retry = false;
                if (priority == PRELOAD) IDLE.add(this);
            }
            dispatch();
            return true;
        }

        @Override
        public void run() {
            synchronized (LOCK) { discardLocked(); }
            dispatch();
        }

        private void discardLocked() {
            generation++;
            priority = PRELOAD;
            retry = false;
            WAITING.remove(this);
            IDLE.remove(this);
            if (ready != null) {
                ready.closeLocked();
                ready = null;
            }
            if (request != null) {
                request.cancelLocked();
                request = null;
            }
        }
    }

    static final class Image implements AutoCloseable {
        final NativeImage image;
        final long decodeNanos;
        private long reservation;
        private long generation;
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
            synchronized (LOCK) { closeLocked(); }
            dispatch();
        }

        private void closeLocked() {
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
        private final State state;
        private boolean started, finished, cancelled, ownsReservation = true;
        private NativeImage ready;
        private IOException failure;
        private long decodeNanos;

        Request(State state) { this.state = state; }

        @Override
        public void run() {
            synchronized (LOCK) {
                if (cancelled || started) return;
                started = true;
            }
            NativeImage decoded = null;
            IOException error = null;
            long startedAt = System.nanoTime();
            try {
                decoded = state.decoder.read(state.data);
                if ((long) decoded.getWidth() * decoded.getHeight() * 4 != state.expectedBytes) {
                    throw new IOException("Decoded texture size disagrees with its dimensions");
                }
            } catch (IOException | RuntimeException exception) {
                error = exception instanceof IOException io ? io : new IOException("Texture decode failed", exception);
            } finally {
                synchronized (LOCK) {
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
                        if (state.request == this && state.priority == PRELOAD) IDLE.add(state);
                    }
                    LOCK.notifyAll();
                }
                dispatch();
            }
        }

        Image takeOrRead() throws IOException {
            // A queued decode can run here; an already running worker is reused instead of cancelled and repeated.
            EXECUTOR.remove(this);
            run();
            try {
                synchronized (LOCK) {
                    while (!finished && !cancelled) LOCK.wait();
                    if (failure != null) throw failure;
                    if (ready == null) return null;
                    Image result = new Image(ready, state.expectedBytes, decodeNanos);
                    ready = null;
                    ownsReservation = false;
                    return result;
                }
            } catch (InterruptedException error) {
                synchronized (LOCK) { cancelLocked(); }
                dispatch();
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while decoding model texture", error);
            }
        }

        private void cancelLocked() {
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
            LOCK.notifyAll();
        }

        private void releaseReservation() {
            if (ownsReservation) {
                ownsReservation = false;
                release(state.expectedBytes);
            }
        }
    }
}
