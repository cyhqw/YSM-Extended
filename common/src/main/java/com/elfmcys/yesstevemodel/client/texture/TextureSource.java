package com.elfmcys.yesstevemodel.client.texture;

import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.mojang.blaze3d.platform.NativeImage;
import rip.ysm.imagestream.avif.AvifDecoder;
import rip.ysm.imagestream.webp.WebpDecoder;

import java.awt.image.BufferedImage;
import java.awt.image.ComponentSampleModel;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;
import java.awt.image.SinglePixelPackedSampleModel;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;

/** Keeps the authored bytes for reloads without transcoding them to an intermediate PNG. */
final class TextureSource {
    final byte[] data;
    private final int format;
    private final int width;
    private final int height;
    private volatile String pixelCacheKey;

    TextureSource(byte[] data, int format, int width, int height) {
        this.data = data;
        this.format = format == 0 ? YSMFolderDeserializer.detectFormat(data) : format;
        this.width = width;
        this.height = height;
    }

    long estimatedBytes() {
        long pngBytes = TexturePredecoder.pngBytes(data);
        return pngBytes > 0 ? pngBytes : pixelBytes(width, height);
    }

    NativeImage decode() throws IOException {
        if (format == -1) {
            long bytes = pixelBytes(width, height);
            if (bytes <= 0 || bytes > data.length) throw new IOException("Invalid RGBA texture");
            NativeImage image = new NativeImage(width, height, false);
            try {
                image.getPixelBytes().put(data, 0, (int) bytes);
                return image;
            } catch (RuntimeException | Error error) {
                image.close();
                throw error;
            }
        }
        if (format != 4 && format != 5) {
            return NativeImage.read(new ByteArrayInputStream(data));
        }
        TexturePixelCache cache = null;
        String cacheKey = pixelCacheKey;
        if (cacheKey == null) pixelCacheKey = cacheKey = TexturePixelCache.sourceKey(data, format, width, height);
        try {
            cache = TexturePixelCache.shared();
            try (var pixels = cache.read(cacheKey)) {
                if (pixels != null) {
                    NativeImage image = new NativeImage(pixels.width, pixels.height, false);
                    try {
                        image.getPixelBytes().put(pixels.rgba());
                        return image;
                    } catch (RuntimeException | Error error) {
                        image.close();
                        throw error;
                    }
                }
            }
        } catch (RuntimeException | LinkageError unavailable) {
            // Original source bytes remain sufficient when the optional cache cannot be opened.
        }
        BufferedImage image;
        try {
            image = format == 4 ? WebpLosslessDecoder.tryDecode(data) : null;
            if (image == null) image = format == 4 ? new WebpDecoder().read(data) : new AvifDecoder().read(data);
        } catch (Exception error) {
            throw new IOException("Could not decode model texture", error);
        }
        if (image == null) throw new IOException("Could not decode model texture");
        NativeImage decoded;
        try {
            decoded = copyPixels(image);
        } finally {
            image.flush();
        }
        if (cache != null) cache.write(cacheKey, decoded.getWidth(), decoded.getHeight(), decoded.getPixelBytes());
        return decoded;
    }

    private static NativeImage copyPixels(BufferedImage image) {
        int width = image.getWidth(), height = image.getHeight();
        NativeImage nativeImage = new NativeImage(width, height, false);
        try {
            copyPixels(image, nativeImage.getPixelBytes());
            return nativeImage;
        } catch (RuntimeException | Error error) {
            nativeImage.close();
            throw error;
        }
    }

    static void copyPixels(BufferedImage image, ByteBuffer pixels) {
        int width = image.getWidth(), height = image.getHeight();
        IntBuffer target = pixels.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        var raster = image.getRaster();
        int x = raster.getMinX() - raster.getSampleModelTranslateX();
        int y = raster.getMinY() - raster.getSampleModelTranslateY();
        if (!image.isAlphaPremultiplied()) {
            if (raster instanceof WebpLosslessDecoder.RgbaRaster
                    && raster.getDataBuffer() instanceof DataBufferByte buffer
                    && raster.getSampleModel() instanceof ComponentSampleModel samples
                    && Arrays.equals(samples.getBandOffsets(), new int[]{0, 1, 2, 3})) {
                int stride = samples.getScanlineStride();
                int offset = buffer.getOffset() + y * stride + x * 4;
                byte[] data = buffer.getData();
                if (stride == width * 4) pixels.put(data, offset, width * height * 4);
                else for (int row = 0; row < height; row++, offset += stride) pixels.put(data, offset, width * 4);
                return;
            }
            if (image.getType() == BufferedImage.TYPE_4BYTE_ABGR
                    && raster.getDataBuffer() instanceof DataBufferByte buffer && buffer.getNumBanks() == 1
                    && raster.getSampleModel() instanceof ComponentSampleModel samples && samples.getPixelStride() == 4) {
                int stride = samples.getScanlineStride();
                int offset = buffer.getOffset() + y * stride + x * 4;
                byte[] data = buffer.getData();
                // The WebP lossless decoder's ABGR raster becomes RGBA through the JDK's bulk endian-swap copy.
                if (stride == width * 4) {
                    target.put(ByteBuffer.wrap(data, offset, width * height * 4).order(ByteOrder.BIG_ENDIAN).asIntBuffer());
                } else {
                    for (int row = 0; row < height; row++, offset += stride) {
                        target.put(ByteBuffer.wrap(data, offset, width * 4).order(ByteOrder.BIG_ENDIAN).asIntBuffer());
                    }
                }
                return;
            }
            if ((image.getType() == BufferedImage.TYPE_INT_RGB || image.getType() == BufferedImage.TYPE_INT_ARGB)
                    && raster.getDataBuffer() instanceof DataBufferInt buffer && buffer.getNumBanks() == 1
                    && raster.getSampleModel() instanceof SinglePixelPackedSampleModel samples) {
                int stride = samples.getScanlineStride();
                int offset = buffer.getOffset() + y * stride + x;
                int[] data = buffer.getData();
                int[] row = new int[width];
                int opaque = image.getType() == BufferedImage.TYPE_INT_RGB ? 0xff000000 : 0;
                for (int index = 0; index < height; index++, offset += stride) {
                    for (int column = 0; column < width; column++) row[column] = rgba(data[offset + column] | opaque);
                    target.put(row);
                }
                return;
            }
        }
        // Color conversion and un-premultiplication remain the AWT reader's responsibility for other layouts.
        int[] row = new int[width];
        for (int index = 0; index < height; index++) {
            image.getRGB(0, index, width, 1, row, 0, width);
            for (int column = 0; column < width; column++) row[column] = rgba(row[column]);
            target.put(row);
        }
    }

    private static int rgba(int argb) {
        return (argb & 0xff00ff00) | (argb & 0xff) << 16 | (argb >>> 16 & 0xff);
    }

    private static long pixelBytes(int width, int height) {
        if (width <= 0 || height <= 0) return -1;
        long pixels = (long) width * height;
        return pixels <= Integer.MAX_VALUE / 4 ? pixels * 4 : -1;
    }
}
