package com.elfmcys.yesstevemodel.client.texture;

import com.elfmcys.yesstevemodel.YesSteveModel;
import rip.ysm.imagestream.utility.DataByteLittle;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.awt.image.PixelInterleavedSampleModel;
import java.awt.image.WritableRaster;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Reuses ImageStream's lossless codec with a CPU-only, tightly packed RGBA raster. */
final class WebpLosslessDecoder {
    private static final Access ACCESS = access();

    private WebpLosslessDecoder() {}

    /** Null delegates other formats (including animated WebP) to the existing reader. */
    static BufferedImage tryDecode(byte[] data) throws IOException {
        if (ACCESS == null || data.length < 12 || fourCC(data, 0) != 0x46464952 || fourCC(data, 8) != 0x50424557) return null;
        for (int offset = 12; offset <= data.length - 8;) {
            int type = fourCC(data, offset);
            long size = Integer.toUnsignedLong(fourCC(data, offset + 4));
            int start = offset + 8;
            if (size > data.length - start) throw new IOException("Truncated WebP chunk");
            if (type == 0x20385056 || type == 0x4d494e41 || type == 0x464d4e41) return null; // VP8 / ANIM / ANMF
            if (type == 0x58385056 && size > 0 && (data[start] & 2) != 0) return null; // Animated VP8X
            if (type == 0x4c385056) { // VP8L
                if (size < 5 || data[start] != 0x2f) throw new IOException("Invalid lossless WebP header");
                int header = fourCC(data, start + 1);
                if ((header >>> 29) != 0) return null;
                int width = (header & 0x3fff) + 1;
                int height = ((header >>> 14) & 0x3fff) + 1;
                RgbaRaster raster = new RgbaRaster(width, height);
                try {
                    Object decoder = ACCESS.constructor.newInstance(new DataByteLittle(Arrays.copyOfRange(data, start, start + (int) size)));
                    ACCESS.decode.invoke(decoder, raster, true, width, height);
                } catch (InvocationTargetException error) {
                    if (error.getCause() instanceof Error cause) throw cause;
                    throw new IOException("Could not decode lossless WebP", error.getCause());
                } catch (ReflectiveOperationException error) {
                    throw new IOException("Could not invoke ImageStream lossless decoder", error);
                }
                var colors = new ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_sRGB),
                        true, false, Transparency.TRANSLUCENT, DataBuffer.TYPE_BYTE);
                return new BufferedImage(colors, raster, false, null);
            }
            long next = start + size + (size & 1);
            if (next > data.length) break;
            offset = (int) next;
        }
        return null;
    }

    private static int fourCC(byte[] data, int offset) {
        return (data[offset] & 255) | (data[offset + 1] & 255) << 8
                | (data[offset + 2] & 255) << 16 | (data[offset + 3] & 255) << 24;
    }

    private record Access(Constructor<?> constructor, Method decode) {}

    private static Access access() {
        try {
            // Keep dependency internals out of our package/module. An incompatible codec retains its public path.
            Class<?> decoder = Class.forName("rip.ysm.imagestream.webp.data.WDecoder", false, DataByteLittle.class.getClassLoader());
            Constructor<?> constructor = decoder.getDeclaredConstructor(DataByteLittle.class);
            Method decode = decoder.getDeclaredMethod("decodeImageStream", WritableRaster.class, boolean.class, int.class, int.class);
            if (constructor.trySetAccessible() && decode.trySetAccessible()) return new Access(constructor, decode);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            YesSteveModel.LOGGER.debug("[YSM Load] ImageStream raster acceleration unavailable; using its public decoder", error);
        }
        return null;
    }

    /** No AWT drawing/dirty tracking: the codec owns these pixels until the final upload copy. */
    static final class RgbaRaster extends WritableRaster {
        private final byte[] pixels;
        private final int stride;
        private final int offset;

        RgbaRaster(int width, int height) {
            this(new PixelInterleavedSampleModel(DataBuffer.TYPE_BYTE, width, height, 4, Math.multiplyExact(width, 4), new int[]{0, 1, 2, 3}),
                    new DataBufferByte(Math.multiplyExact(Math.multiplyExact(width, height), 4)),
                    new Rectangle(width, height), new Point(), null);
        }

        private RgbaRaster(PixelInterleavedSampleModel samples, DataBufferByte buffer, Rectangle bounds, Point origin, WritableRaster parent) {
            super(samples, buffer, bounds, origin, parent);
            pixels = buffer.getData();
            stride = samples.getScanlineStride();
            offset = buffer.getOffset() - origin.y * stride - origin.x * 4;
        }

        private int index(int x, int y) {
            if (x < minX || y < minY || x >= minX + width || y >= minY + height) throw new ArrayIndexOutOfBoundsException("Pixel outside raster");
            return offset + y * stride + x * 4;
        }

        @Override
        public Object getDataElements(int x, int y, Object out) {
            int i = index(x, y);
            byte[] rgba = out == null ? new byte[4] : (byte[]) out;
            System.arraycopy(pixels, i, rgba, 0, 4);
            return rgba;
        }

        @Override
        public void setDataElements(int x, int y, Object in) {
            int i = index(x, y);
            byte[] rgba = (byte[]) in;
            System.arraycopy(rgba, 0, pixels, i, 4);
        }

        @Override
        public WritableRaster createWritableChild(int x, int y, int w, int h, int childX, int childY, int[] bands) {
            WritableRaster child = super.createWritableChild(x, y, w, h, childX, childY, bands);
            if (bands != null) return child;
            // Color-indexed streams decode into a narrower view before expanding in place.
            return new RgbaRaster((PixelInterleavedSampleModel) child.getSampleModel(), (DataBufferByte) child.getDataBuffer(),
                    child.getBounds(), new Point(child.getSampleModelTranslateX(), child.getSampleModelTranslateY()), this);
        }
    }
}
