package com.elfmcys.yesstevemodel.resource;

import com.github.ustc_zzzz.imageio.avif.AVIFImageReaderSpi;
import com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.io.IOException;

/** Use JDK image readers for BMP/JPEG and explicit bundled providers for WebP/AVIF. */
public final class TextureImageDecoder {
    private TextureImageDecoder() {}

    public static BufferedImage read(byte[] data, int format) throws IOException {
        if (format == 4) {
            BufferedImage image = WebpLosslessImageDecoder.read(data);
            if (image != null) return image;
        }
        return readWithImageIO(data, format);
    }

    public static BufferedImage readWithImageIO(byte[] data, int format) throws IOException {
        return withReader(data, format, reader -> {
            BufferedImage image = reader.read(0);
            if (format == 5 && image.getColorModel().hasAlpha()) {
                // The pinned JNI emits BGRA, but its Java reader describes ABGR. Reorder bands, not pixels.
                var rgba = image.getRaster().createWritableChild(0, 0, image.getWidth(), image.getHeight(),
                        0, 0, new int[]{1, 2, 3, 0});
                return new BufferedImage(image.getColorModel(), rgba, false, null);
            }
            return image;
        });
    }

    public static Dimension dimensions(byte[] data, int format) throws IOException {
        if (format == 4) {
            Dimension dimensions = WebpLosslessImageDecoder.dimensions(data);
            if (dimensions != null) return dimensions;
        }
        if (format == 5) {
            Dimension dimensions = AvifDimensions.read(data);
            if (dimensions != null) return dimensions;
        }
        return withReader(data, format, reader -> new Dimension(reader.getWidth(0), reader.getHeight(0)));
    }

    private static ImageReader standardReader(String format) throws IOException {
        var readers = ImageIO.getImageReadersByFormatName(format);
        if (!readers.hasNext()) throw new IOException("No ImageIO reader for " + format);
        return readers.next();
    }

    private static <T> T withReader(byte[] data, int format, Read<T> operation) throws IOException {
        try {
            ImageReader reader = switch (format) {
                case 1 -> standardReader("BMP");
                case 3 -> standardReader("JPEG");
                case 4 -> new WebPImageReaderSpi().createReaderInstance();
                case 5 -> new AVIFImageReaderSpi().createReaderInstance();
                default -> throw new IOException("Unsupported model image format: " + format);
            };
            // Preserve WebP's previous unknown-length stream semantics: flat model textures can exceed
            // the reader's 2048:1 source expansion ratio. Its absolute allocation limit still applies.
            // AVIF benefits from a known length when transferring compressed input to JNI.
            try (var input = new EncodedImageInputStream(data, format != 4)) {
                reader.setInput(input, false, true);
                return operation.read(reader);
            } finally {
                reader.dispose();
            }
        } catch (LinkageError error) {
            throw new IOException("Model image decoder unavailable for format " + format + " on "
                    + System.getProperty("os.name") + "/" + System.getProperty("os.arch"), error);
        } catch (RuntimeException error) {
            throw new IOException("Could not decode model image format " + format, error);
        }
    }

    @FunctionalInterface
    private interface Read<T> {
        T read(ImageReader reader) throws IOException;
    }
}
