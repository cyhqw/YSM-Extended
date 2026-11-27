package com.elfmcys.yesstevemodel.client.texture;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/** Combines alpha extraction, visibility classification and 8x8 tile aggregation. */
final class TextureAlpha {
    static final int TILE_SIZE = 8;
    private static final long ALPHA_MASK = 0xff000000ff000000L;
    private static final VarHandle FLAG_WORDS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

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
        ByteBuffer source = rgba.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int uniform = flagsForAlpha(rgba.get(3) & 255);
        for (int y = 0; y < height; y++) {
            int row = y * width;
            int tiles = pixels + y / TILE_SIZE * tileColumns;
            for (int tile = 0; tile < tileColumns; tile++) {
                int start = tile * TILE_SIZE, end = Math.min(start + TILE_SIZE, width);
                if (end - start == TILE_SIZE) {
                    int offset = (row + start) * 4;
                    long a = source.getLong(offset), b = source.getLong(offset + 8);
                    long c = source.getLong(offset + 16), d = source.getLong(offset + 24);
                    int flag = ((a | b | c | d) & ALPHA_MASK) == 0 ? 2
                            : ((a & b & c & d) & ALPHA_MASK) == ALPHA_MASK ? 1 : 0;
                    if (flag != 0) {
                        // Eight fully transparent/opaque pixels need four loads and one packed flag store.
                        FLAG_WORDS.set(flags, row + start, flag == 1 ? 0x0101010101010101L : 0x0202020202020202L);
                        flags[tiles + tile] |= (byte) flag;
                        if (flag != uniform) uniform = 0;
                        continue;
                    }
                }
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
