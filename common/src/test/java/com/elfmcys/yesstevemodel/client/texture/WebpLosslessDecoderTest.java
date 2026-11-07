package com.elfmcys.yesstevemodel.client.texture;

import org.junit.jupiter.api.Test;
import rip.ysm.imagestream.webp.WebpDecoder;

import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class WebpLosslessDecoderTest {
    @Test
    void losslessPixelsMatchPublicDecoderForPalettesGradientsNoiseAndTransparentColors() throws Exception {
        for (int pattern = 0; pattern < 4; pattern++) {
            for (int[] size : new int[][]{{1, 1}, {1, 23}, {31, 1}, {37, 29}, {97, 71}}) {
                byte[] webp = fixture(pattern + "-" + size[0] + "x" + size[1]);
                BufferedImage expected = new WebpDecoder().read(webp);
                BufferedImage actual = WebpLosslessDecoder.tryDecode(webp);
                assertNotNull(actual, "The pinned ImageStream version must use the fast path");
                assertPixels(expected, actual);
                if (size[0] > 3 && size[1] > 3) assertPixels(expected.getSubimage(1, 2, 2, 2), actual.getSubimage(1, 2, 2, 2));
            }
        }
    }

    @Test
    void rasterChildrenPreserveStrideTranslationBandViewsAndBounds() {
        var root = new WebpLosslessDecoder.RgbaRaster(7, 5);
        byte[] rgba = {3, 7, 11, (byte) 255};
        WritableRaster child = root.createWritableChild(2, 1, 3, 2, -4, 8, null);
        assertInstanceOf(WebpLosslessDecoder.RgbaRaster.class, child);
        child.setDataElements(-3, 9, rgba);
        assertArrayEquals(rgba, (byte[]) root.getDataElements(3, 2, null));
        assertArrayEquals(rgba, (byte[]) child.getDataElements(-3, 9, null));
        assertEquals(255, child.getSample(-3, 9, 3));
        var bands = root.createWritableChild(0, 0, 7, 5, 0, 0, new int[]{3, 0});
        assertArrayEquals(new int[]{255, 3}, bands.getPixel(3, 2, (int[]) null));
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> child.getDataElements(-5, 8, null));
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> child.setDataElements(-4, 10, rgba));
    }

    @Test
    void containerParsingHandlesPaddingAndDelegatesLossyAnimatedOrOtherFormats() throws Exception {
        byte[] encoded = fixture("0-37x29");
        byte[] padded = new byte[encoded.length + 10];
        System.arraycopy(encoded, 0, padded, 0, 12);
        ByteBuffer header = ByteBuffer.wrap(padded).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(4, padded.length - 8).putInt(12, 0x4b4e554a).putInt(16, 1); // JUNK, odd-sized chunk
        System.arraycopy(encoded, 12, padded, 22, encoded.length - 12);
        assertPixels(new WebpDecoder().read(encoded), WebpLosslessDecoder.tryDecode(padded));
        assertNull(WebpLosslessDecoder.tryDecode(new byte[0]));
        assertNull(WebpLosslessDecoder.tryDecode("not a WebP file".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        header.putInt(12, 0x20385056);
        assertNull(WebpLosslessDecoder.tryDecode(padded));
        header.putInt(12, 0x58385056);
        padded[20] = 2;
        assertNull(WebpLosslessDecoder.tryDecode(padded));
        header.putInt(12, 0x4b4e554a).putInt(16, Integer.MAX_VALUE);
        assertThrows(IOException.class, () -> WebpLosslessDecoder.tryDecode(padded));
    }

    static void assertPixels(BufferedImage expected, BufferedImage actual) {
        assertEquals(expected.getWidth(), actual.getWidth());
        assertEquals(expected.getHeight(), actual.getHeight());
        ByteBuffer copied = ByteBuffer.allocateDirect(actual.getWidth() * actual.getHeight() * 4);
        TextureSource.copyPixels(actual, copied);
        for (int y = 0; y < expected.getHeight(); y++) {
            for (int x = 0; x < expected.getWidth(); x++) {
                int argb = expected.getRGB(x, y);
                assertEquals(argb, actual.getRGB(x, y), "Pixel at " + x + "," + y);
                int offset = (y * actual.getWidth() + x) * 4;
                assertEquals(argb, (copied.get(offset + 3) & 255) << 24 | (copied.get(offset) & 255) << 16
                        | (copied.get(offset + 1) & 255) << 8 | (copied.get(offset + 2) & 255));
            }
        }
    }

    private static byte[] fixture(String name) throws IOException {
        try (var input = WebpLosslessDecoderTest.class.getResourceAsStream("/texture/webp/" + name + ".webp")) {
            assertNotNull(input);
            return input.readAllBytes();
        }
    }
}
