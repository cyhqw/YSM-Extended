package com.elfmcys.yesstevemodel.client.texture;

import java.nio.ByteBuffer;

/** Combines alpha extraction, visibility classification and 8x8 tile aggregation. */
final class TextureAlpha {
    static final int TILE_SIZE = 8;

    private TextureAlpha() {}

    static OuterFileTexture.AlphaData classify(ByteBuffer rgba, int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid texture alpha dimensions");
        int pixels = Math.multiplyExact(width, height);
        int tileColumns = Math.ceilDiv(width, TILE_SIZE);
        int tileRows = Math.ceilDiv(height, TILE_SIZE);
        if ((long) pixels * 4 > rgba.capacity()) {
            throw new IllegalArgumentException("Invalid texture alpha dimensions or RGBA buffer");
        }
        byte[] flags = new byte[Math.addExact(pixels, Math.multiplyExact(tileColumns, tileRows))];
        int uniform = flagsForAlpha(rgba.get(3) & 255);
        for (int y = 0; y < height; y++) {
            int row = y * width;
            int tiles = pixels + y / TILE_SIZE * tileColumns;
            for (int tile = 0; tile < tileColumns; tile++) {
                int start = tile * TILE_SIZE, end = Math.min(start + TILE_SIZE, width);
                int tileFlags = 0;
                for (int x = start; x < end; x++) {
                    byte flag = (byte) flagsForAlpha(rgba.get((row + x) * 4 + 3) & 255);
                    flags[row + x] = flag;
                    tileFlags |= flag;
                    if (flag != uniform) uniform = 0;
                }
                flags[tiles + tile] |= (byte) tileFlags;
            }
        }
        return new OuterFileTexture.AlphaData(width, height, flags, true, uniform, 0, 0, 0);
    }

    private static int flagsForAlpha(int alpha) {
        return alpha == 0 ? 2 : alpha == 255 ? 1 : 7;
    }
}
