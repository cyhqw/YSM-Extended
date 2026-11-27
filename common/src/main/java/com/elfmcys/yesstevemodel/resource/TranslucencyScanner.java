package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Objects;

/** Pixel-alpha indices and region caches shared by scanners with independent mesh results. */
public class TranslucencyScanner {
    private static final int TILE_SIZE = 8;
    private final AlphaIndex[] indexes;
    private final boolean[] results;

    public static final int FLAG_VISIBLE = 1;
    public static final int FLAG_HAS_HOLE = 2;
    public static final int FLAG_TRANSLUCENT = 4;

    public TranslucencyScanner(BufferedImage[] images, int expectedCount) {
        this.indexes = new AlphaIndex[images.length];
        for (int i = 0; i < images.length; i++) {
            if (images[i] != null) {
                this.indexes[i] = new AlphaIndex(images[i]);
            }
        }
        this.results = new boolean[Math.max(expectedCount, indexes.length)];
    }

    public TranslucencyScanner(OuterFileTexture.AlphaData[] images, int expectedCount) {
        this.indexes = new AlphaIndex[images.length];
        for (int i = 0; i < images.length; i++) {
            if (images[i] != null) this.indexes[i] = new AlphaIndex(images[i]);
        }
        this.results = new boolean[Math.max(expectedCount, indexes.length)];
    }

    TranslucencyScanner(AlphaIndex[] indexes, int expectedCount) {
        this.indexes = indexes;
        this.results = new boolean[Math.max(expectedCount, indexes.length)];
    }

    public TranslucencyScanner fork(int expectedCount) {
        return new TranslucencyScanner(indexes, expectedCount);
    }

    public boolean[] getResults() {
        return results;
    }

    boolean isCacheable() {
        return Arrays.stream(indexes).allMatch(Objects::nonNull);
    }

    public int scan(RawYsmModel.RawFace face) {
        float minU = face.u[0], maxU = face.u[0];
        float minV = face.v[0], maxV = face.v[0];
        for (int i = 1; i < 4; i++) {
            minU = Math.min(minU, face.u[i]);
            maxU = Math.max(maxU, face.u[i]);
            minV = Math.min(minV, face.v[i]);
            maxV = Math.max(maxV, face.v[i]);
        }
        return scanBounds(minU, maxU, minV, maxV);
    }

    /** Batch normal/xyz/uv input; no per-face objects or temporary UV arrays. */
    public byte[] scanPacked(float[] faces) {
        if (faces.length % 23 != 0) throw new IllegalArgumentException("Invalid packed face data");
        byte[] result = new byte[faces.length / 23];
        for (int face = 0; face < result.length; face++) {
            int start = face * 23;
            float minU = faces[start + 6], maxU = minU, minV = faces[start + 7], maxV = minV;
            for (int i = 1; i < 4; i++) {
                minU = Math.min(minU, faces[start + 6 + i * 5]); maxU = Math.max(maxU, faces[start + 6 + i * 5]);
                minV = Math.min(minV, faces[start + 7 + i * 5]); maxV = Math.max(maxV, faces[start + 7 + i * 5]);
            }
            result[face] = (byte) scanBounds(minU, maxU, minV, maxV);
        }
        return result;
    }

    private int scanBounds(float minU, float maxU, float minV, float maxV) {

        boolean hasValidImage = false;
        boolean hasVisible = false;
        boolean hasHole = false;
        boolean hasTranslucent = false;

        for (int i = 0; i < indexes.length; i++) {
            AlphaIndex index = indexes[i];
            if (index == null) continue;
            hasValidImage = true;

            int imgW = index.width;
            int imgH = index.height;

            int startX = (int) Math.floor(minU * imgW + 0.01f);
            int endX = (int) Math.floor(maxU * imgW - 0.01f);
            if (endX < startX) endX = startX;

            int startY = (int) Math.floor(minV * imgH + 0.01f);
            int endY = (int) Math.floor(maxV * imgH - 0.01f);
            if (endY < startY) endY = startY;

            startX = Math.max(0, Math.min(startX, imgW - 1));
            endX = Math.max(0, Math.min(endX, imgW - 1));
            startY = Math.max(0, Math.min(startY, imgH - 1));
            endY = Math.max(0, Math.min(endY, imgH - 1));

            int flags = index.query(startX, endX, startY, endY);
            hasVisible |= (flags & FLAG_VISIBLE) != 0;
            hasHole |= (flags & FLAG_HAS_HOLE) != 0;
            boolean textureHasTranslucent = (flags & FLAG_TRANSLUCENT) != 0;
            hasTranslucent |= textureHasTranslucent;

            if (textureHasTranslucent) results[i] = true;
        }

        if (!hasValidImage) return FLAG_VISIBLE;

        int mask = 0;
        if (hasVisible) mask |= FLAG_VISIBLE;
        if (hasHole) mask |= FLAG_HAS_HOLE;
        if (hasTranslucent) mask |= FLAG_TRANSLUCENT;
        return mask;
    }

    static final class AlphaIndex {
        private final int width;
        private final int height;
        private final byte[] pixelFlags;
        private final int tileColumns;
        private final int prefixStride;
        private final int[] visiblePrefix;
        private final int[] holePrefix;
        private final int[] translucentPrefix;
        private final int uniformFlags;
        private final Long2ByteOpenHashMap regions = new Long2ByteOpenHashMap();

        private AlphaIndex(BufferedImage image) {
            this(alphaData(image));
        }

        private static OuterFileTexture.AlphaData alphaData(BufferedImage image) {
            int width = image.getWidth(), height = image.getHeight();
            byte[] alpha = new byte[width * height];
            int[] row = new int[width];
            for (int y = 0; y < height; y++) {
                image.getRGB(0, y, width, 1, row, 0, width);
                for (int x = 0; x < width; x++) alpha[y * width + x] = (byte) (row[x] >>> 24);
            }
            return new OuterFileTexture.AlphaData(width, height, alpha);
        }

        AlphaIndex(OuterFileTexture.AlphaData image) {
            this.width = image.width();
            this.height = image.height();
            this.pixelFlags = image.alpha();
            this.tileColumns = (width + TILE_SIZE - 1) / TILE_SIZE;
            int tileRows = (height + TILE_SIZE - 1) / TILE_SIZE;
            this.prefixStride = tileColumns + 1;

            byte[] tileFlags;
            int tileOffset;
            int uniform;
            if (image.classified()) {
                tileFlags = pixelFlags;
                tileOffset = width * height;
                uniform = image.uniformFlags();
            } else {
                tileFlags = new byte[tileColumns * tileRows];
                tileOffset = 0;
                uniform = flagsForAlpha(pixelFlags[0] & 0xFF);
                for (int y = 0; y < height; y++) {
                    int tileRowOffset = (y / TILE_SIZE) * tileColumns;
                    int pixelRowOffset = y * width;
                    for (int x = 0; x < width; x++) {
                        byte flags = (byte) flagsForAlpha(pixelFlags[pixelRowOffset + x] & 0xFF);
                        if (flags != uniform) uniform = 0;
                        pixelFlags[pixelRowOffset + x] = flags;
                        tileFlags[tileRowOffset + x / TILE_SIZE] |= flags;
                    }
                }
            }

            this.uniformFlags = uniform;
            if (uniform != 0) {
                this.visiblePrefix = this.holePrefix = this.translucentPrefix = null;
                return;
            }

            int prefixSize = prefixStride * (tileRows + 1);
            this.visiblePrefix = new int[prefixSize];
            this.holePrefix = new int[prefixSize];
            this.translucentPrefix = new int[prefixSize];

            for (int tileY = 0; tileY < tileRows; tileY++) {
                int visibleCount = 0;
                int holeCount = 0;
                int translucentCount = 0;
                int tileRowOffset = tileY * tileColumns;
                int prefixRowOffset = (tileY + 1) * prefixStride;
                int previousPrefixRowOffset = tileY * prefixStride;

                for (int tileX = 0; tileX < tileColumns; tileX++) {
                    int flags = tileFlags[tileOffset + tileRowOffset + tileX];
                    if ((flags & FLAG_VISIBLE) != 0) visibleCount++;
                    if ((flags & FLAG_HAS_HOLE) != 0) holeCount++;
                    if ((flags & FLAG_TRANSLUCENT) != 0) translucentCount++;

                    int prefixIndex = prefixRowOffset + tileX + 1;
                    visiblePrefix[prefixIndex] = visiblePrefix[previousPrefixRowOffset + tileX + 1] + visibleCount;
                    holePrefix[prefixIndex] = holePrefix[previousPrefixRowOffset + tileX + 1] + holeCount;
                    translucentPrefix[prefixIndex] = translucentPrefix[previousPrefixRowOffset + tileX + 1] + translucentCount;
                }
            }
        }

        private int query(int startX, int endX, int startY, int endY) {
            if (uniformFlags != 0) return uniformFlags;
            if (width > 65536 || height > 65536) return queryRegion(startX, endX, startY, endY);
            long key = (long) startX << 48 | (long) endX << 32 | (long) startY << 16 | endY;
            byte cached = regions.get(key);
            if (cached != 0) return cached;
            int flags = queryRegion(startX, endX, startY, endY);
            if (regions.size() < 8192) regions.put(key, (byte) flags);
            return flags;
        }

        private int queryRegion(int startX, int endX, int startY, int endY) {
            int fullStartX = ((startX + TILE_SIZE - 1) / TILE_SIZE) * TILE_SIZE;
            int fullEndX = ((endX + 1) / TILE_SIZE) * TILE_SIZE;
            int fullStartY = ((startY + TILE_SIZE - 1) / TILE_SIZE) * TILE_SIZE;
            int fullEndY = ((endY + 1) / TILE_SIZE) * TILE_SIZE;

            if (fullStartX >= fullEndX || fullStartY >= fullEndY) {
                return scanPixels(startX, endX, startY, endY, 0);
            }

            int flags = queryFullTiles(
                    fullStartX / TILE_SIZE,
                    fullEndX / TILE_SIZE,
                    fullStartY / TILE_SIZE,
                    fullEndY / TILE_SIZE
            );
            if (flags == FLAG_VISIBLE + FLAG_HAS_HOLE + FLAG_TRANSLUCENT) return flags;

            flags = scanPixels(startX, endX, startY, fullStartY - 1, flags);
            if (flags == FLAG_VISIBLE + FLAG_HAS_HOLE + FLAG_TRANSLUCENT) return flags;

            flags = scanPixels(startX, endX, fullEndY, endY, flags);
            if (flags == FLAG_VISIBLE + FLAG_HAS_HOLE + FLAG_TRANSLUCENT) return flags;

            flags = scanPixels(startX, fullStartX - 1, fullStartY, fullEndY - 1, flags);
            if (flags == FLAG_VISIBLE + FLAG_HAS_HOLE + FLAG_TRANSLUCENT) return flags;

            return scanPixels(fullEndX, endX, fullStartY, fullEndY - 1, flags);
        }

        private int queryFullTiles(int startTileX, int endTileX, int startTileY, int endTileY) {
            int flags = 0;
            if (prefixCount(visiblePrefix, startTileX, endTileX, startTileY, endTileY) > 0) {
                flags |= FLAG_VISIBLE;
            }
            if (prefixCount(holePrefix, startTileX, endTileX, startTileY, endTileY) > 0) {
                flags |= FLAG_HAS_HOLE;
            }
            if (prefixCount(translucentPrefix, startTileX, endTileX, startTileY, endTileY) > 0) {
                flags |= FLAG_TRANSLUCENT;
            }
            return flags;
        }

        private int prefixCount(int[] prefix, int startTileX, int endTileX, int startTileY, int endTileY) {
            int topLeft = startTileY * prefixStride + startTileX;
            int topRight = startTileY * prefixStride + endTileX;
            int bottomLeft = endTileY * prefixStride + startTileX;
            int bottomRight = endTileY * prefixStride + endTileX;
            return prefix[bottomRight] - prefix[topRight] - prefix[bottomLeft] + prefix[topLeft];
        }

        private int scanPixels(int startX, int endX, int startY, int endY, int flags) {
            if (startX > endX || startY > endY) return flags;

            for (int y = startY; y <= endY; y++) {
                int rowOffset = y * width;
                for (int x = startX; x <= endX; x++) {
                    flags |= pixelFlags[rowOffset + x];
                    if (flags == FLAG_VISIBLE + FLAG_HAS_HOLE + FLAG_TRANSLUCENT) return flags;
                }
            }
            return flags;
        }

        private static int flagsForAlpha(int alpha) {
            if (alpha == 0) return FLAG_HAS_HOLE;
            if (alpha == 255) return FLAG_VISIBLE;
            return FLAG_VISIBLE | FLAG_HAS_HOLE | FLAG_TRANSLUCENT;
        }
    }
}
