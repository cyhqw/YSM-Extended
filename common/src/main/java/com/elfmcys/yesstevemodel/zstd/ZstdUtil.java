package com.elfmcys.yesstevemodel.zstd;

import com.elfmcys.yesstevemodel.model.cache.DecompressionBudget;
import com.elfmcys.yesstevemodel.model.cache.ModelPayload;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Objects;

import static sun.misc.Unsafe.ARRAY_BYTE_BASE_OFFSET;

public final class ZstdUtil {

    private ZstdUtil() {}

    public static byte[] compress(byte[] input, int level) {
        return compress(input, 0, input.length, level);
    }

    public static byte[] compress(byte[] input, int inputOffset, int inputLength, int level) {
        Objects.checkFromIndexSize(inputOffset, inputLength, input.length);
        if (level < 3 || level > 4) {
            level = 3;
        }
        CompressionParameters parameters = CompressionParameters.compute(level, -1);
        ZstdCompressor compressor = new ZstdCompressor();
        byte[] buffer = new byte[compressor.maxCompressedLength(inputLength)];
        long inputAddress = (long) ARRAY_BYTE_BASE_OFFSET + inputOffset;
        long inputLimit = inputAddress + inputLength;
        long outputAddress = ARRAY_BYTE_BASE_OFFSET;
        long outputLimit = outputAddress + buffer.length;

        long output = outputAddress;
        output += ZstdFrameCompressor.writeMagic(buffer, output, outputLimit);
        output += ZstdFrameCompressor.writeFrameHeader(buffer, output, outputLimit, inputLength, parameters.getWindowSize());
        output += ZstdFrameCompressor.compressFrame(input, inputAddress, inputLimit, buffer, output, outputLimit, parameters);
//        output += ZstdFrameCompressor.writeChecksum(buffer, output, outputLimit, input, inputAddress, inputLimit);

        int compressedSize = (int) (output - outputAddress);
        if (compressedSize == buffer.length) {
            return buffer;
        }
        byte[] result = new byte[compressedSize];
        System.arraycopy(buffer, 0, result, 0, compressedSize);
        return result;
    }

    public static byte[] decompress(byte[] input) {
        return decompress(input, 0, input.length);
    }

    public static byte[] decompress(byte[] input, int offset, int length) {
        // Compatibility boundary for callers that do not own a payload. Model loaders use
        // decompressLeased so their reservations survive until parsing has finished.
        try (ModelPayload payload = decompressLeased(input, offset, length)) {
            return payload.data();
        }
    }

    /** Complete RFC 8878 frame. Do not use this method for legacy YSM wire encoding. */
    public static byte[] compressStandard(byte[] input, int offset, int length, int level) {
        ByteBuffer frame = compressStandardFrame(input, offset, length, level);
        return Arrays.copyOf(frame.array(), frame.remaining());
    }

    /** The valid frame occupies the returned buffer's remaining range. */
    public static ByteBuffer compressStandardFrame(byte[] input, int offset, int length, int level) {
        Objects.checkFromIndexSize(offset, length, input.length);
        DecompressionBudget.shared().checkModelSize(length);
        long bound = (long) length + (length >>> 8) + 64;
        byte[] output = new byte[Math.toIntExact(bound)];
        long inputAddress = (long) ARRAY_BYTE_BASE_OFFSET + offset;
        int size = ZstdFrameCompressor.compress(input, inputAddress, inputAddress + length,
                output, ARRAY_BYTE_BASE_OFFSET, (long) ARRAY_BYTE_BASE_OFFSET + output.length, level);
        return ByteBuffer.wrap(output, 0, size);
    }

    public static ModelPayload decompressLeased(byte[] input) {
        return decompressLeased(input, 0, input.length);
    }

    public static ModelPayload decompressLeased(byte[] input, int offset, int length) {
        return decompressLeased(input, offset, length, -1, false);
    }

    public static ModelPayload decompressLeased(byte[] input, int offset, int length,
                                                long expectedSize, boolean requireChecksum) {
        return decompressLeased(input, offset, length, expectedSize, requireChecksum, true);
    }

    public static ModelPayload decompressLeased(byte[] input, int offset, int length,
                                                long expectedSize, boolean requireChecksum, boolean waitForBudget) {
        FrameInfo frame = inspectFrame(input, offset, length, requireChecksum);
        DecompressionBudget budget = DecompressionBudget.shared();
        if (expectedSize < -1) throw new IllegalArgumentException("Invalid expected decompressed size");
        if (expectedSize >= 0 && frame.contentSize >= 0 && expectedSize != frame.contentSize) {
            throw malformed("Frame content size disagrees with cache payload length");
        }
        long size = expectedSize >= 0 ? expectedSize : frame.contentSize;
        if (size < 0) {
            // Unknown-length frames are uncommon. A bounded counting pass avoids retaining
            // growing buffers and needing two full model allocations during trimming.
            size = countDecompressedBytes(input, offset, length, budget, waitForBudget);
            if (size < 0) return null;
        }
        int outputSize = budget.checkModelSize(size);
        DecompressionBudget.Lease lease = waitForBudget ? budget.reserve(outputSize) : budget.tryReserve(outputSize);
        if (lease == null) return null;
        try {
            byte[] output = new byte[outputSize];
            if (outputSize == 0) {
                // The direct decoder returns immediately for an empty destination, so a
                // stream must still validate the frame and its checksum in this case.
                long actual = countDecompressedBytes(input, offset, length, budget, waitForBudget);
                if (actual < 0) {
                    lease.close();
                    return null;
                }
                if (actual != 0) {
                    throw malformed("Frame produced more bytes than declared");
                }
            } else {
                long inputAddress = (long) ARRAY_BYTE_BASE_OFFSET + offset;
                int actual = new ZstdFrameDecompressor().decompress(input, inputAddress, inputAddress + length,
                        output, ARRAY_BYTE_BASE_OFFSET, (long) ARRAY_BYTE_BASE_OFFSET + output.length);
                if (actual != outputSize) throw malformed("Frame produced fewer bytes than declared");
            }
            return new ModelPayload(output, lease);
        } catch (RuntimeException | Error e) {
            lease.close();
            throw e;
        }
    }

    private static long countDecompressedBytes(byte[] input, int offset, int length, DecompressionBudget budget, boolean waitForBudget) {
        int capacity = (int) Math.min(64L * 1024, budget.limits().modelBytes());
        DecompressionBudget.Lease reservation = waitForBudget ? budget.reserve(capacity) : budget.tryReserve(capacity);
        if (reservation == null) return -1;
        try (DecompressionBudget.Lease scratch = reservation;
             ZstdInputStream in = new ZstdInputStream(new ByteArrayInputStream(input, offset, length))) {
            byte[] buffer = new byte[capacity];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                budget.checkModelSize(total);
            }
            return total;
        } catch (IOException e) {
            throw malformed(e.getMessage());
        }
    }

    /** Checks ranges and unsigned lengths before the low-level decoder touches Unsafe. */
    private static FrameInfo inspectFrame(byte[] input, int offset, int length, boolean requireChecksum) {
        Objects.checkFromIndexSize(offset, length, input.length);
        int end = offset + length;
        int position = offset;
        requireAvailable(position, 5, end);
        if ((input[position] & 0xFF) != 0x28 || (input[position + 1] & 0xFF) != 0xB5
                || (input[position + 2] & 0xFF) != 0x2F || (input[position + 3] & 0xFF) != 0xFD) {
            throw malformed("Invalid Zstd magic");
        }
        position += 4;
        int descriptor = input[position++] & 0xFF;
        if ((descriptor & 0x18) != 0 || (descriptor & 3) != 0) {
            throw malformed("Unsupported Zstd frame descriptor or dictionary");
        }
        boolean checksum = (descriptor & 4) != 0;
        if (requireChecksum && !checksum) throw malformed("Cache frame checksum is missing");
        boolean singleSegment = (descriptor & 0x20) != 0;
        if (!singleSegment) {
            requireAvailable(position, 1, end);
            int windowDescriptor = input[position++] & 0xFF;
            long windowBase = 1L << (10 + (windowDescriptor >>> 3));
            long window = windowBase + (windowBase / 8) * (windowDescriptor & 7);
            if (window > ZstdFrameDecompressor.MAX_WINDOW_SIZE) throw malformed("Zstd window is too large");
        }
        int contentFlag = descriptor >>> 6;
        int sizeBytes = contentFlag == 0 ? (singleSegment ? 1 : 0) : 1 << contentFlag;
        requireAvailable(position, sizeBytes, end);
        long contentSize = -1;
        if (sizeBytes != 0) {
            contentSize = 0;
            for (int i = 0; i < sizeBytes; i++) {
                contentSize |= (input[position++] & 0xFFL) << (i * 8);
            }
            if (sizeBytes == 2) contentSize += 256;
            if (contentSize < 0) throw malformed("Unsigned Zstd content length exceeds supported range");
            DecompressionBudget.shared().checkModelSize(contentSize);
        }
        boolean last;
        long uncompressedMinimum = 0;
        do {
            requireAvailable(position, 3, end);
            int header = (input[position] & 0xFF) | ((input[position + 1] & 0xFF) << 8)
                    | ((input[position + 2] & 0xFF) << 16);
            position += 3;
            last = (header & 1) != 0;
            int type = (header >>> 1) & 3;
            int blockSize = header >>> 3;
            if (type == 3 || blockSize > 128 * 1024) throw malformed("Invalid Zstd block");
            int storedSize = type == 1 ? 1 : blockSize;
            requireAvailable(position, storedSize, end);
            position += storedSize;
            if (type != 2) {
                uncompressedMinimum += blockSize;
                DecompressionBudget.shared().checkModelSize(uncompressedMinimum);
                if (contentSize >= 0 && uncompressedMinimum > contentSize) {
                    throw malformed("Zstd blocks exceed declared content size");
                }
            }
        } while (!last);
        if (checksum) {
            requireAvailable(position, 4, end);
            position += 4;
        }
        if (position != end) throw malformed("Trailing bytes or concatenated Zstd frames are not supported");
        return new FrameInfo(contentSize);
    }

    private static void requireAvailable(int position, int bytes, int end) {
        if (bytes < 0 || bytes > end - position) throw malformed("Truncated Zstd frame");
    }

    private static MalformedInputException malformed(String message) {
        return new MalformedInputException(0, message);
    }

    private record FrameInfo(long contentSize) {
    }
}
