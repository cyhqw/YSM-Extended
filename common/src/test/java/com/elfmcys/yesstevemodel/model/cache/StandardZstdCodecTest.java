package com.elfmcys.yesstevemodel.model.cache;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import com.elfmcys.yesstevemodel.algorithms.YsmZstd;
import com.elfmcys.yesstevemodel.security.YsmCrypt;
import com.elfmcys.yesstevemodel.zstd.ZstdInputStream;
import com.elfmcys.yesstevemodel.zstd.ZstdUtil;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class StandardZstdCodecTest {
    @AfterEach
    void restoreLimits() {
        DecompressionBudget.setLimitsSupplier(() -> new DecompressionBudget.Limits(
                DecompressionBudget.DEFAULT_MODEL_BYTES, DecompressionBudget.DEFAULT_TOTAL_BYTES));
        assertEquals(0, DecompressionBudget.shared().reservedBytes(), "Every payload must release its reservation");
    }

    @Test
    void standardFramesIncludeChecksumAndLegacyWireBytesStayStable() throws Exception {
        byte[] raw = "abc".getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(HexFormat.of().parseHex("28b52ffd2403e0ead4616263"), YsmZstd.compress(raw));
        byte[] frame = StandardZstdCodec.compress(raw);
        try (ZstdInputStream in = new ZstdInputStream(new ByteArrayInputStream(frame))) {
            assertArrayEquals(raw, in.readAllBytes(), "A standard reader must accept the complete frame");
        }
        try (ModelPayload payload = StandardZstdCodec.decompress(frame, raw.length)) {
            assertArrayEquals(raw, payload.data());
            assertEquals(raw.length, DecompressionBudget.shared().reservedBytes());
        }
        frame[frame.length - 1] ^= 1;
        assertThrows(RuntimeException.class, () -> StandardZstdCodec.decompress(frame, raw.length));
    }

    @Test
    void rejectsTruncationTrailingDataAndLengthLiesWithoutRetainingMemory() {
        byte[] frame = StandardZstdCodec.compress(new byte[]{1, 2, 3});
        assertThrows(RuntimeException.class, () -> StandardZstdCodec.decompress(Arrays.copyOf(frame, frame.length - 1), 3));
        assertThrows(RuntimeException.class, () -> StandardZstdCodec.decompress(Arrays.copyOf(frame, frame.length + 1), 3));
        assertThrows(RuntimeException.class, () -> StandardZstdCodec.decompress(frame, Long.MAX_VALUE));
        assertThrows(RuntimeException.class, () -> StandardZstdCodec.decompress(frame, 0));
        // A signed-negative interpretation must never turn an unsigned eight-byte size into "unknown".
        byte[] oversized = HexFormat.of().parseHex("28b52ffde4ffffffffffffffff01000000000000");
        assertThrows(RuntimeException.class, () -> ZstdUtil.decompressLeased(oversized));
    }

    @Test
    void unknownLengthFramesAreBoundedAndEmptyFramesStillValidateChecksums() throws Exception {
        byte[] raw = new byte[4096];
        Arrays.fill(raw, (byte) 'x');
        byte[] known = StandardZstdCodec.compress(raw);
        int descriptor = known[4] & 0xFF;
        int contentFlag = descriptor >>> 6;
        int headerEnd = 5 + (((descriptor & 0x20) != 0) ? 0 : 1)
                + (contentFlag == 0 ? 1 : 1 << contentFlag);
        byte[] unknown = new byte[6 + known.length - headerEnd];
        System.arraycopy(known, 0, unknown, 0, 4);
        unknown[4] = 4; // checksum present, no content-size field
        unknown[5] = 0x30; // 64 KiB window
        System.arraycopy(known, headerEnd, unknown, 6, known.length - headerEnd);
        try (ModelPayload payload = ZstdUtil.decompressLeased(unknown)) {
            assertArrayEquals(raw, payload.data());
        }
        DecompressionBudget.setLimitsSupplier(() -> new DecompressionBudget.Limits(32, 64));
        assertThrows(RuntimeException.class, () -> ZstdUtil.decompressLeased(unknown));
        byte[] empty = StandardZstdCodec.compress(new byte[0]);
        try (ModelPayload payload = StandardZstdCodec.decompress(empty, 0)) {
            assertEquals(0, payload.data().length);
        }
        empty[empty.length - 1] ^= 1;
        assertThrows(RuntimeException.class, () -> StandardZstdCodec.decompress(empty, 0));
    }

    @Test
    void encryptedCacheKeepsItsLeaseUntilParsingEndsAndBadPacketsAreRejected() throws Exception {
        byte[] key = new byte[56];
        byte[] raw = "model data".getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = YsmCrypt.encryptServerCache(raw, key, 0, 0);
        try (YsmCrypt.CachePayload payload = YsmCrypt.readInPlace(encrypted, key)) {
            assertArrayEquals(raw, payload.data());
            assertEquals(32, payload.formatVersion());
            assertEquals(raw.length, DecompressionBudget.shared().reservedBytes());
        }
        byte[] packet = YsmCrypt.encrypt(raw, key, false).data();
        packet[0] ^= 1;
        assertThrows(SecurityException.class, () -> YsmCrypt.decrypt(packet, key));
    }

    @Test
    void embeddedLengthsAreValidatedBeforeAllocating() {
        try (var buffer = new com.elfmcys.yesstevemodel.security.YSMByteBuf(io.netty.buffer.Unpooled.buffer())) {
            buffer.writeVarInt(Integer.MAX_VALUE);
            assertThrows(IllegalArgumentException.class, buffer::readByteArray);
            buffer.setOffset(0);
            assertThrows(IllegalArgumentException.class, buffer::readString);
        }
    }
}
