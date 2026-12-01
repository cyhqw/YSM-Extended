package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.resource.webp.lossless.VP8LDecoder;
import com.twelvemonkeys.imageio.ImageReaderBase;

import java.awt.Dimension;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.awt.image.Raster;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Static, unprofiled VP8L writes directly to RGBA; other WebP variants retain the ImageIO reader. */
public final class WebpLosslessImageDecoder {
    private WebpLosslessImageDecoder() {}

    public static Dimension dimensions(byte[] data) throws IOException {
        Header header = header(data);
        return header == null ? null : new Dimension(header.width, header.height);
    }

    public static boolean decodeInto(byte[] data, ByteBuffer rgba) throws IOException {
        Frame frame = open(data);
        if (frame == null) return false;
        frame.decodeInto(rgba);
        return true;
    }

    public static Frame open(byte[] data) throws IOException {
        Header header = header(data);
        return header == null ? null : new Frame(data, header, pixelBytes(header));
    }

    public static final class Frame {
        private final byte[] data;
        private final Header header;
        private final int size;

        private Frame(byte[] data, Header header, int size) {
            this.data = data; this.header = header; this.size = size;
        }

        public int width() { return header.width; }
        public int height() { return header.height; }
        public void decodeInto(ByteBuffer rgba) throws IOException { decode(data, rgba, header, size); }
    }

    static BufferedImage read(byte[] data) throws IOException {
        Header header = header(data);
        if (header == null) return null;
        int size = pixelBytes(header);
        byte[] pixels = new byte[size];
        decode(data, ByteBuffer.wrap(pixels), header, size);
        var colors = new ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_sRGB), true, false,
                Transparency.TRANSLUCENT, DataBuffer.TYPE_BYTE);
        var raster = Raster.createInterleavedRaster(new DataBufferByte(pixels, size), header.width, header.height,
                header.width * 4, 4, new int[]{0, 1, 2, 3}, null);
        return new BufferedImage(colors, raster, false, null);
    }

    private static void decode(byte[] data, ByteBuffer rgba, Header header, int size) throws IOException {
        if (rgba.capacity() < size || rgba.limit() < size || rgba.isReadOnly()) throw new IOException("Invalid RGBA output buffer");
        try (var input = new EncodedImageInputStream(data, false)) {
            input.setByteOrder(ByteOrder.LITTLE_ENDIAN);
            input.seek(header.offset);
            new VP8LDecoder(input, false).readVP8Lossless(new RgbaRaster(rgba, header.width, header.height),
                    true, null, header.width, header.height);
        } catch (RuntimeException error) {
            throw new IOException("Could not decode lossless WebP", error);
        }
    }

    private static int pixelBytes(Header header) throws IOException {
        long bytes = (long) header.width * header.height * 4;
        if (bytes > Integer.MAX_VALUE) throw new IOException("WebP image is too large");
        ImageReaderBase.validateSourceSize(bytes, -1, 2048);
        return (int) bytes;
    }

    private static Header header(byte[] data) throws IOException {
        if (data.length < 12 || integer(data, 0) != 0x46464952 || integer(data, 8) != 0x50424557) return null;
        long end = Integer.toUnsignedLong(integer(data, 4)) + 8;
        if (end > data.length || end < 12) throw new IOException("Invalid WebP container size");
        Header result = null;
        int canvasWidth = 0, canvasHeight = 0;
        for (int position = 12; position < end;) {
            if (end - position < 8) throw new IOException("Invalid WebP chunk");
            int type = integer(data, position);
            long size = Integer.toUnsignedLong(integer(data, position + 4));
            long next = position + 8L + size + (size & 1);
            if (next > end) throw new IOException("Invalid WebP chunk size");
            if (type == 0x58385056) { // VP8X
                if (size < 10) throw new IOException("Invalid extended WebP header");
                if ((data[position + 8] & 0x22) != 0) return null; // animation or ICC profile
                canvasWidth = integer24(data, position + 12) + 1;
                canvasHeight = integer24(data, position + 15) + 1;
            } else if (type == 0x4c385056) { // VP8L
                if (size < 5 || data[position + 8] != 0x2f) throw new IOException("Invalid lossless WebP header");
                int bits = integer(data, position + 9);
                if (bits >>> 29 != 0) throw new IOException("Unsupported lossless WebP version");
                if (result != null) return null;
                result = new Header((bits & 0x3fff) + 1, (bits >>> 14 & 0x3fff) + 1, position + 8);
            } else if (type == 0x20385056 || type == 0x4d494e41 || type == 0x464d4e41
                    || type == 0x50434349 || type == 0x48504c41) return null; // VP8 / ANIM / ANMF / ICCP / ALPH
            position = (int) next;
        }
        if (result != null && canvasWidth != 0 && (result.width != canvasWidth || result.height != canvasHeight)) return null;
        return result;
    }

    private static int integer(byte[] data, int offset) {
        return (data[offset] & 255) | (data[offset + 1] & 255) << 8
                | (data[offset + 2] & 255) << 16 | (data[offset + 3] & 255) << 24;
    }

    private static int integer24(byte[] data, int offset) {
        return (data[offset] & 255) | (data[offset + 1] & 255) << 8 | (data[offset + 2] & 255) << 16;
    }

    private record Header(int width, int height, int offset) {}
}
