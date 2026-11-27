package com.elfmcys.yesstevemodel.resource;

import javax.imageio.stream.ImageInputStreamImpl;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Objects;

/** The model already owns immutable encoded bytes; seeking needs no second memory cache. */
final class EncodedImageInputStream extends ImageInputStreamImpl {
    private static final VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private byte[] data;
    private final boolean knownLength;

    EncodedImageInputStream(byte[] data) {
        this(data, true);
    }

    EncodedImageInputStream(byte[] data, boolean knownLength) {
        this.data = Objects.requireNonNull(data);
        this.knownLength = knownLength;
    }

    @Override
    public int read() throws IOException {
        checkClosed();
        bitOffset = 0;
        return streamPos < data.length ? data[(int) streamPos++] & 255 : -1;
    }

    @Override
    public int read(byte[] target, int offset, int length) throws IOException {
        checkClosed();
        Objects.checkFromIndexSize(offset, length, target.length);
        bitOffset = 0;
        if (length == 0) return 0;
        if (streamPos >= data.length) return -1;
        int count = Math.min(length, data.length - (int) streamPos);
        System.arraycopy(data, (int) streamPos, target, offset, count);
        streamPos += count;
        return count;
    }

    @Override
    public int readInt() throws IOException {
        checkClosed();
        if (streamPos > data.length - 4L) return super.readInt();
        bitOffset = 0;
        int value = (int) INTS.get(data, (int) streamPos);
        streamPos += 4;
        return byteOrder == ByteOrder.LITTLE_ENDIAN ? value : Integer.reverseBytes(value);
    }

    @Override
    public long readLong() throws IOException {
        checkClosed();
        if (streamPos > data.length - 8L) return super.readLong();
        bitOffset = 0;
        long value = (long) LONGS.get(data, (int) streamPos);
        streamPos += 8;
        return byteOrder == ByteOrder.LITTLE_ENDIAN ? value : Long.reverseBytes(value);
    }

    @Override
    public long length() {
        return data == null || !knownLength ? -1 : data.length;
    }

    @Override
    public void close() throws IOException {
        super.close();
        data = null;
    }
}
