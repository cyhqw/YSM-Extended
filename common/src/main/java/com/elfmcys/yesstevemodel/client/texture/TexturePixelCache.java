package com.elfmcys.yesstevemodel.client.texture;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.cache.DecompressionBudget;
import com.elfmcys.yesstevemodel.model.cache.ModelCacheStore;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Optional decoded pixels for codecs that are considerably slower than loading a compressed RGBA cache. */
final class TexturePixelCache {
    private static final int MAGIC = 0x59534d50;
    private static final int VERSION = 3; // Preserve transparent padding in VP8L color-index tables.
    private static final int HEADER = 16;
    private static final int MAX_WRITES = 2;
    private static final Semaphore WRITE_SLOTS = new Semaphore(MAX_WRITES);
    private static final ThreadPoolExecutor WRITER = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(MAX_WRITES - 1), task -> {
                Thread thread = new Thread(task, "YSM Texture Cache Writer");
                thread.setDaemon(true);
                return thread;
            });
    private final Path root;
    private final ModelCacheStore objects;

    private static final class Holder {
        private static final TexturePixelCache INSTANCE = new TexturePixelCache(LocalModelRepository.CACHE_INTERNAL.resolve("pixels/v1"));
    }

    static TexturePixelCache shared() { return Holder.INSTANCE; }

    TexturePixelCache(Path root) {
        this.root = root;
        this.objects = new ModelCacheStore(root);
    }

    static String sourceKey(byte[] encoded, int format, int width, int height) {
        String source = format + ":" + width + ":" + height + ":" + ModelCacheStore.digest(encoded);
        return ModelCacheStore.digest(source.getBytes(StandardCharsets.US_ASCII));
    }

    Pixels read(String key) {
        YsmCrypt.CachePayload payload = null;
        try {
            Path pointer = pointer(key);
            if (!Files.isRegularFile(pointer)) return null;
            byte[] name;
            try (var input = Files.newInputStream(pointer)) {
                name = input.readNBytes(65);
            }
            if (name.length != 64) return null;
            payload = objects.readIfBudgetAvailable(objects.object(new String(name, StandardCharsets.US_ASCII)));
            if (payload == null) return null;
            byte[] data = payload.data();
            if (payload.formatVersion() != VERSION || data.length < HEADER) return null;
            ByteBuffer header = ByteBuffer.wrap(data);
            if (header.getInt() != MAGIC || header.getInt() != VERSION) return null;
            int width = header.getInt(), height = header.getInt();
            long bytes = pixelBytes(width, height);
            if (bytes < 0 || bytes != data.length - HEADER) return null;
            Pixels pixels = new Pixels(width, height, payload);
            payload = null;
            return pixels;
        } catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.debug("[YSM Load] Rebuilding decoded texture cache: {}", key, error);
            return null;
        } finally {
            if (payload != null) payload.close();
        }
    }

    void write(String key, int width, int height, ByteBuffer rgba) {
        if (!WRITE_SLOTS.tryAcquire()) return;
        DecompressionBudget.Lease reservation = null;
        boolean submitted = false;
        try {
            long bytes = pixelBytes(width, height);
            if (bytes < 0 || bytes != rgba.remaining()) return;
            int size = DecompressionBudget.shared().checkModelSize(bytes + HEADER);
            reservation = DecompressionBudget.shared().tryReserve(size);
            if (reservation == null) return;
            // Detach native pixels on the decoding thread; compression owns only this admitted snapshot and its lease.
            byte[] data = new byte[size];
            ByteBuffer.wrap(data).putInt(MAGIC).putInt(VERSION).putInt(width).putInt(height);
            rgba.duplicate().get(data, HEADER, (int) bytes);
            DecompressionBudget.Lease ownership = reservation;
            WRITER.execute(() -> persist(key, data, ownership));
            submitted = true;
        } catch (RuntimeException | LinkageError | OutOfMemoryError error) {
            YesSteveModel.LOGGER.debug("[YSM Load] Could not queue decoded texture cache: {}", key, error);
        } finally {
            if (!submitted) {
                if (reservation != null) reservation.close();
                WRITE_SLOTS.release();
            }
        }
    }

    private void persist(String key, byte[] data, DecompressionBudget.Lease reservation) {
        try (reservation; var payload = new YsmCrypt.CachePayload(data, VERSION)) {
            ModelCacheStore.Reference reference = objects.write(payload);
            ModelCacheStore.writeAtomic(pointer(key), objects.objectName(reference).getBytes(StandardCharsets.US_ASCII));
        } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError error) {
            YesSteveModel.LOGGER.debug("[YSM Load] Could not persist decoded texture cache: {}", key, error);
        } finally {
            WRITE_SLOTS.release();
        }
    }

    /** Benchmark/test barrier after decode producers stop; never used on the game load path. */
    static void awaitWrites() throws InterruptedException {
        WRITE_SLOTS.acquire(MAX_WRITES);
        WRITE_SLOTS.release(MAX_WRITES);
    }

    private Path pointer(String key) { return root.resolve("sources").resolve(key + ".ref"); }

    private static long pixelBytes(int width, int height) {
        if (width <= 0 || height <= 0) return -1;
        long pixels = (long) width * height;
        return pixels <= (Integer.MAX_VALUE - HEADER) / 4 ? pixels * 4 : -1;
    }

    static final class Pixels implements AutoCloseable {
        final int width;
        final int height;
        private final YsmCrypt.CachePayload payload;

        private Pixels(int width, int height, YsmCrypt.CachePayload payload) {
            this.width = width;
            this.height = height;
            this.payload = payload;
        }

        ByteBuffer rgba() {
            byte[] data = payload.data();
            return ByteBuffer.wrap(data, HEADER, data.length - HEADER).slice();
        }

        @Override public void close() { payload.close(); }
    }
}
