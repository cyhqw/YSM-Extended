package com.elfmcys.yesstevemodel.client.texture;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextureSourceTest {
    @Test
    void rasterCopiesPreserveChannelsAlphaPremultiplicationAndCroppedStrides() {
        int[] types = {BufferedImage.TYPE_4BYTE_ABGR, BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB,
                BufferedImage.TYPE_4BYTE_ABGR_PRE, BufferedImage.TYPE_INT_ARGB_PRE,
                BufferedImage.TYPE_3BYTE_BGR, BufferedImage.TYPE_BYTE_GRAY};
        int[] colors = {0x00123456, 0x01234567, 0x7f2468ac, 0xfeabcdef, 0xfffedcba};
        for (int type : types) {
            BufferedImage image = new BufferedImage(7, 5, type);
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) image.setRGB(x, y, colors[(x + y) % colors.length]);
            }
            assertPixels(image);
            assertPixels(image.getSubimage(2, 1, 3, 2));
        }
    }

    private static void assertPixels(BufferedImage image) {
        ByteBuffer rgba = ByteBuffer.allocateDirect(image.getWidth() * image.getHeight() * 4);
        TextureSource.copyPixels(image, rgba);
        for (int y = 0, offset = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++, offset += 4) {
                int expected = image.getRGB(x, y);
                assertEquals(expected >>> 16 & 255, rgba.get(offset) & 255, "red, image type " + image.getType());
                assertEquals(expected >>> 8 & 255, rgba.get(offset + 1) & 255, "green, image type " + image.getType());
                assertEquals(expected & 255, rgba.get(offset + 2) & 255, "blue, image type " + image.getType());
                assertEquals(expected >>> 24, rgba.get(offset + 3) & 255, "alpha, image type " + image.getType());
            }
        }
    }
}
