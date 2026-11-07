package com.elfmcys.yesstevemodel.client.texture;

import com.elfmcys.yesstevemodel.model.cache.DecompressionBudget;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class TexturePixelCacheTest {
    @TempDir Path directory;

    @Test
    void cachedPixelsRoundTripAndKeepTheirReservationUntilCopied() throws Exception {
        TexturePixelCache cache = new TexturePixelCache(directory);
        byte[] encoded = {1, 2, 3};
        byte[] rgba = {17, 31, 63, (byte) 128, 29, 47, 89, (byte) 255};
        String key = TexturePixelCache.sourceKey(encoded, 4, 2, 1);
        assertNotEquals(key, TexturePixelCache.sourceKey(encoded, 5, 2, 1));
        assertNotEquals(key, TexturePixelCache.sourceKey(new byte[]{1, 2, 4}, 4, 2, 1));
        byte[] source = rgba.clone();
        cache.write(key, 2, 1, ByteBuffer.wrap(source));
        java.util.Arrays.fill(source, (byte) 0);
        TexturePixelCache.awaitWrites();
        long initial = DecompressionBudget.shared().reservedBytes();
        try (var pixels = cache.read(key)) {
            assertNotNull(pixels);
            assertEquals(2, pixels.width);
            assertEquals(1, pixels.height);
            byte[] copied = new byte[rgba.length];
            pixels.rgba().get(copied);
            assertArrayEquals(rgba, copied);
            assertEquals(initial + 16 + rgba.length, DecompressionBudget.shared().reservedBytes());
        }
        assertEquals(initial, DecompressionBudget.shared().reservedBytes());
    }

    @Test
    void nestedPixelReadReturnsAMissImmediatelyWhenParentModelsFillTheBudget() throws Exception {
        TexturePixelCache cache = new TexturePixelCache(directory);
        String key = TexturePixelCache.sourceKey(new byte[]{3, 2, 1}, 4, 1, 1);
        cache.write(key, 1, 1, ByteBuffer.wrap(new byte[]{1, 2, 3, 4}));
        TexturePixelCache.awaitWrites();
        DecompressionBudget budget = DecompressionBudget.shared();
        long initial = budget.reservedBytes();
        var parents = new ArrayList<DecompressionBudget.Lease>();
        try {
            while (budget.reservedBytes() < budget.limits().totalBytes()) {
                parents.add(budget.reserve(Math.min(budget.limits().modelBytes(), budget.limits().totalBytes() - budget.reservedBytes())));
            }
            assertTimeoutPreemptively(Duration.ofSeconds(1), () -> assertNull(cache.read(key)));
        } finally {
            parents.forEach(DecompressionBudget.Lease::close);
        }
        try (var pixels = cache.read(key)) {
            assertNotNull(pixels, "Memory pressure must not invalidate an otherwise usable pixel cache");
        }
        assertEquals(initial, budget.reservedBytes());
    }
}
