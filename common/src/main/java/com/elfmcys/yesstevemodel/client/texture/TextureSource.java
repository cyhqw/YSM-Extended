package com.elfmcys.yesstevemodel.client.texture;

import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.elfmcys.yesstevemodel.resource.TextureImageDecoder;
import com.elfmcys.yesstevemodel.resource.WebpLosslessImageDecoder;
import com.elfmcys.yesstevemodel.mixin.client.NativeImageAccessor;
import com.mojang.blaze3d.platform.NativeImage;
import org.lwjgl.system.MemoryUtil;

import java.awt.image.BufferedImage;
import java.awt.image.ComponentSampleModel;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;
import java.awt.image.SinglePixelPackedSampleModel;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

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
        if (format != 4 && format != 5) return decodeUncached();
        TexturePixelCache cache = null;
        String cacheKey = pixelCacheKey;
        if (cacheKey == null) pixelCacheKey = cacheKey = TexturePixelCache.sourceKey(data, format, width, height);
        try {
            cache = TexturePixelCache.shared();
            try (var pixels = cache.read(cacheKey)) {
                if (pixels != null) {
                    NativeImage image = new NativeImage(pixels.width, pixels.height, false);
                    try {
                        pixelBytes(image).put(pixels.rgba());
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
        NativeImage decoded = decodeUncached();
        if (cache != null) cache.write(cacheKey, decoded.getWidth(), decoded.getHeight(), pixelBytes(decoded));
        return decoded;
    }

    /** Codec and pixel transfer only; cache policy stays outside the decoder. */
    NativeImage decodeUncached() throws IOException {
        if (format == -1) {
            long bytes = pixelBytes(width, height);
            if (bytes <= 0 || bytes > data.length) throw new IOException("Invalid RGBA texture");
            NativeImage image = new NativeImage(width, height, false);
            try {
                pixelBytes(image).put(data, 0, (int) bytes);
                return image;
            } catch (RuntimeException | Error error) {
                image.close();
                throw error;
            }
        }
        // NativeImage validates a PNG header before invoking STB in 1.21.1.
        if (format == 2) {
            return NativeImage.read(new ByteArrayInputStream(data));
        }
        if (format == 4) {
            var frame = WebpLosslessImageDecoder.open(data);
            if (frame != null) {
                NativeImage decoded = new NativeImage(frame.width(), frame.height(), false);
                try {
                    frame.decodeInto(pixelBytes(decoded));
                    return decoded;
                } catch (IOException | RuntimeException | Error error) {
                    decoded.close();
                    throw error;
                }
            }
        }
        BufferedImage image;
        try {
            image = TextureImageDecoder.readWithImageIO(data, format);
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
        return decoded;
    }

    private static NativeImage copyPixels(BufferedImage image) {
        int width = image.getWidth(), height = image.getHeight();
        NativeImage nativeImage = new NativeImage(width, height, false);
        try {
            copyPixels(image, pixelBytes(nativeImage));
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
            if (image.getColorModel() instanceof ComponentColorModel colors && colors.getColorSpace().isCS_sRGB()
                    && colors.getNumColorComponents() == 3 && colors.getComponentSize(0) == 8
                    && colors.getComponentSize(1) == 8 && colors.getComponentSize(2) == 8
                    && (!colors.hasAlpha() || colors.getComponentSize(3) == 8)
                    && raster.getDataBuffer() instanceof DataBufferByte buffer && buffer.getNumBanks() == 1
                    && raster.getSampleModel() instanceof ComponentSampleModel samples
                    && samples.getPixelStride() == (colors.hasAlpha() ? 4 : 3)
                    && singleBank(samples)) {
                int stride = samples.getScanlineStride();
                int step = samples.getPixelStride();
                int offset = buffer.getOffset() + y * stride + x * step;
                byte[] data = buffer.getData();
                int[] bands = samples.getBandOffsets();
                if (step == 4 && bands[0] == 3 && bands[1] == 2 && bands[2] == 1 && bands[3] == 0) {
                    // An ABGR raster becomes RGBA through the JDK's bulk endian-swap copy.
                    if (stride == width * 4) {
                        target.put(ByteBuffer.wrap(data, offset, width * height * 4).order(ByteOrder.BIG_ENDIAN).asIntBuffer());
                    } else {
                        for (int row = 0; row < height; row++, offset += stride) {
                            target.put(ByteBuffer.wrap(data, offset, width * 4).order(ByteOrder.BIG_ENDIAN).asIntBuffer());
                        }
                    }
                    return;
                }
                if (step == 4 && bands[0] == 0 && bands[1] == 1 && bands[2] == 2 && bands[3] == 3) {
                    ByteBuffer bytes = pixels.duplicate();
                    if (stride == width * 4) bytes.put(data, offset, width * height * 4);
                    else for (int row = 0; row < height; row++, offset += stride) bytes.put(data, offset, width * 4);
                    return;
                }
                // AVIF's corrected BGRA view and opaque BGR bypass getRGB and its ARGB intermediate.
                int[] row = new int[width];
                int red = bands[0], green = bands[1], blue = bands[2];
                int alpha = colors.hasAlpha() ? bands[3] : -1;
                for (int index = 0; index < height; index++, offset += stride) {
                    for (int column = 0, source = offset; column < width; column++, source += step) {
                        row[column] = (data[source + red] & 255) | (data[source + green] & 255) << 8
                                | (data[source + blue] & 255) << 16 | (alpha < 0 ? 0xff000000 : (data[source + alpha] & 255) << 24);
                    }
                    target.put(row);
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
        // Other layouts still use the AWT reader for color conversion and un-premultiplication.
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

    private static boolean singleBank(ComponentSampleModel samples) {
        for (int bank : samples.getBankIndices()) if (bank != 0) return false;
        return true;
    }

    /** A borrowed view of an owned RGBA image. Consume it before the decoder or uploader releases the image. */
    static ByteBuffer pixelBytes(NativeImage image) {
        long size = pixelBytes(image.getWidth(), image.getHeight());
        long address = ((NativeImageAccessor) (Object) image).ysm$getPixels();
        if (image.format() != NativeImage.Format.RGBA || address == 0 || size <= 0) {
            throw new IllegalStateException("Expected an allocated RGBA image");
        }
        return MemoryUtil.memByteBuffer(address, (int) size);
    }

    private static long pixelBytes(int width, int height) {
        if (width <= 0 || height <= 0) return -1;
        long pixels = (long) width * height;
        return pixels <= Integer.MAX_VALUE / 4 ? pixels * 4 : -1;
    }
}
