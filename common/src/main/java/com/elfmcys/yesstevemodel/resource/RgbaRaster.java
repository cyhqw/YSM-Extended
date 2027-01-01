package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.resource.webp.lossless.PaletteRaster;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.ComponentSampleModel;
import java.awt.image.DataBuffer;
import java.awt.image.WritableRaster;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.system.MemoryUtil;

/** A borrowed RGBA buffer. The decoder writes upload pixels without an intermediate AWT image. */
final class RgbaRaster extends WritableRaster implements PaletteRaster {
    private final ByteBuffer pixels;
    private final int stride;
    private final long address;
    private static final boolean NATIVE_LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    RgbaRaster(ByteBuffer pixels, int width, int height) {
        super(new ComponentSampleModel(DataBuffer.TYPE_BYTE, width, height, 4, Math.multiplyExact(width, 4),
                new int[]{0, 1, 2, 3}), new Pixels(validate(pixels, width, height)), new Point());
        this.pixels = pixels.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        stride = width * 4;
        address = pixels.isDirect() ? MemoryUtil.memAddress(pixels, 0) : 0;
    }

    private RgbaRaster(RgbaRaster parent, Rectangle bounds, Point translation) {
        super(parent.sampleModel, parent.dataBuffer, bounds, translation, parent);
        pixels = parent.pixels;
        stride = parent.stride;
        address = parent.address;
    }

    private static ByteBuffer validate(ByteBuffer pixels, int width, int height) {
        if ((long) width * height * 4 > pixels.limit() || pixels.isReadOnly()) {
            throw new IllegalArgumentException("Invalid RGBA raster buffer");
        }
        return pixels;
    }

    private int offset(int x, int y) {
        if (x < minX || y < minY || x - minX >= width || y - minY >= height) {
            throw new ArrayIndexOutOfBoundsException("Pixel outside RGBA raster");
        }
        return (y - sampleModelTranslateY) * stride + (x - sampleModelTranslateX) * 4;
    }

    @Override
    public Object getDataElements(int x, int y, Object output) {
        byte[] value = output == null ? new byte[4] : (byte[]) output;
        int offset = offset(x, y);
        // Raster bounds already validate each pixel; the borrowed native buffer stays owned by the decoder caller.
        int rgba = address == 0 ? pixels.getInt(offset) : MemoryUtil.memGetInt(address + offset);
        if (address != 0 && !NATIVE_LITTLE_ENDIAN) rgba = Integer.reverseBytes(rgba);
        value[0] = (byte) rgba;
        value[1] = (byte) (rgba >>> 8);
        value[2] = (byte) (rgba >>> 16);
        value[3] = (byte) (rgba >>> 24);
        return value;
    }

    @Override
    public void setDataElements(int x, int y, Object input) {
        byte[] value = (byte[]) input;
        int offset = offset(x, y);
        int rgba = (value[0] & 255) | (value[1] & 255) << 8 | (value[2] & 255) << 16 | (value[3] & 255) << 24;
        if (address == 0) pixels.putInt(offset, rgba);
        else MemoryUtil.memPutInt(address + offset, NATIVE_LITTLE_ENDIAN ? rgba : Integer.reverseBytes(rgba));
    }

    @Override
    public int getSample(int x, int y, int band) {
        if (band < 0 || band >= 4) throw new ArrayIndexOutOfBoundsException("Invalid RGBA band");
        int offset = offset(x, y) + band;
        return (address == 0 ? pixels.get(offset) : MemoryUtil.memGetByte(address + offset)) & 255;
    }

    @Override
    public void expandPalette(byte[] colorTable, int widthBits) {
        int packed = 1 << widthBits;
        int componentBits = 8 >> widthBits;
        int mask = (1 << componentBits) - 1;
        int blockBytes = packed * 4;
        byte[] expanded = new byte[256 * blockBytes];
        for (int sample = 0; sample < 256; sample++) {
            for (int part = 0; part < packed; part++) {
                int index = sample >>> (part * componentBits) & mask;
                System.arraycopy(colorTable, index * 4, expanded, sample * blockBytes + part * 4, 4);
            }
        }
        int groups = Math.ceilDiv(width, packed);
        for (int y = minY; y - minY < height; y++) {
            // Reverse expansion preserves the packed source samples sharing the destination buffer.
            for (int group = groups - 1; group >= 0; group--) {
                int sample = getSample(minX + group, y, 1);
                int x = group * packed;
                int count = Math.min(packed, width - x) * 4;
                pixels.put(offset(minX + x, y), expanded, sample * blockBytes, count);
            }
        }
    }

    @Override
    public WritableRaster createWritableChild(int x, int y, int width, int height,
                                               int childMinX, int childMinY, int[] bands) {
        if (bands != null) return super.createWritableChild(x, y, width, height, childMinX, childMinY, bands);
        if (width <= 0 || height <= 0 || x < minX || y < minY
                || (long) x + width > (long) minX + this.width || (long) y + height > (long) minY + this.height) {
            throw new java.awt.image.RasterFormatException("Child outside RGBA raster");
        }
        return new RgbaRaster(this, new Rectangle(childMinX, childMinY, width, height),
                new Point(sampleModelTranslateX + childMinX - x, sampleModelTranslateY + childMinY - y));
    }

    private static final class Pixels extends DataBuffer {
        private final ByteBuffer pixels;

        Pixels(ByteBuffer pixels) {
            super(TYPE_BYTE, pixels.capacity());
            this.pixels = pixels.duplicate();
        }

        @Override public int getElem(int index) { return pixels.get(index) & 255; }
        @Override public void setElem(int index, int value) { pixels.put(index, (byte) value); }
        @Override public int getElem(int bank, int index) {
            if (bank != 0) throw new ArrayIndexOutOfBoundsException("Invalid RGBA bank");
            return getElem(index);
        }
        @Override public void setElem(int bank, int index, int value) {
            if (bank != 0) throw new ArrayIndexOutOfBoundsException("Invalid RGBA bank");
            setElem(index, value);
        }
    }
}
