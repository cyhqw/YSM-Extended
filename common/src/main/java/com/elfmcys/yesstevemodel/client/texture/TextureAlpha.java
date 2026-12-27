package com.elfmcys.yesstevemodel.client.texture;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/** Combines alpha extraction, visibility classification and 8x8 tile aggregation. */
public final class TextureAlpha {
    public static final int VISIBLE = 1;
    public static final int HAS_HOLE = 2;
    public static final int TRANSLUCENT = 4;
    public static final int OPAQUE_PASS = 8;
    public static final int TRANSPARENT_PASS = 16;
    public static final int BOTH_PASSES = OPAQUE_PASS | TRANSPARENT_PASS;
    private static final int PASS_SHIFT = Integer.numberOfTrailingZeros(OPAQUE_PASS);

    static final int TILE_SIZE = 8;
    private static final long ALPHA_MASK = 0xff000000ff000000L;
    private static final VarHandle FLAG_WORDS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

    private TextureAlpha() {}

    /** Four face/skin entries per byte. The renderer still consumes the original flag bits. */
    public static void setPasses(byte[] table, int entry, int flags) {
        int slot = entry >>> 2;
        int shift = (entry & 3) * 2;
        int passes = (flags & BOTH_PASSES) >>> PASS_SHIFT;
        table[slot] = (byte) ((table[slot] & ~(3 << shift)) | (passes << shift));
    }

    public static int getPasses(byte[] table, int entry) {
        int shift = (entry & 3) * 2;
        return ((table[entry >>> 2] >>> shift) & 3) << PASS_SHIFT;
    }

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
                    int flag = ((a | b | c | d) & ALPHA_MASK) == 0 ? HAS_HOLE
                            : ((a & b & c & d) & ALPHA_MASK) == ALPHA_MASK ? VISIBLE | OPAQUE_PASS : 0;
                    if (flag != 0) {
                        // Eight fully transparent/opaque pixels need four loads and one packed flag store.
                        FLAG_WORDS.set(flags, row + start, flag * 0x0101010101010101L);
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

    public static int flagsForAlpha(int alpha) {
        if (alpha == 0) return HAS_HOLE;
        if (alpha == 255) return VISIBLE | OPAQUE_PASS;
        // model_alpha.fsh discards below 0.1 and routes 0.99 or higher to the opaque pass.
        int pass = alpha >= 253 ? OPAQUE_PASS : alpha >= 26 ? TRANSPARENT_PASS : 0;
        return VISIBLE | HAS_HOLE | TRANSLUCENT | pass;
    }
}
