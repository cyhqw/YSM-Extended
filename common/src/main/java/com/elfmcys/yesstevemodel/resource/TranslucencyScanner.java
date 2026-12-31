package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.texture.TextureAlpha;
import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.model.cache.ModelBakeCache;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;

import java.awt.image.BufferedImage;

/** Pixel-alpha indices and region caches shared by scanners with independent mesh results. */
public class TranslucencyScanner {
    private static final int TILE_SIZE = 8;
    private final AlphaIndex[] indexes;
    private final boolean[] results;

    public static final int FLAG_VISIBLE = TextureAlpha.VISIBLE;
    public static final int FLAG_HAS_HOLE = TextureAlpha.HAS_HOLE;
    public static final int FLAG_TRANSLUCENT = TextureAlpha.TRANSLUCENT;
    private static final int GEOMETRY_FLAGS = FLAG_VISIBLE | FLAG_HAS_HOLE | FLAG_TRANSLUCENT;
    private static final int ALL_FLAGS = GEOMETRY_FLAGS | TextureAlpha.BOTH_PASSES;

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

    /** Accumulate a single skin before releasing its pixel and tile indices. */
    static void accumulate(AlphaIndex index, RawYsmModel.RawGeometry raw, ModelBakeCache.Geometry result, int skin) {
        int faceIndex = 0;
        boolean classifyPasses = result.alphaPasses.length != 0;
        for (var bone : raw.bones) {
            for (var cube : bone.cubes) {
                for (var face : cube.faces) {
                    if ((faceIndex & 4095) == 0) ModelLoadCheckpoint.check();
                    int flags = scan(index, face, classifyPasses);
                    result.faces[faceIndex] |= (byte) (flags & GEOMETRY_FLAGS);
                    if ((flags & FLAG_TRANSLUCENT) != 0) result.translucent[skin] = true;
                    if (classifyPasses) {
                        int entry = faceIndex * result.translucent.length + skin;
                        TextureAlpha.setPasses(result.alphaPasses, entry, flags);
                    }
                    faceIndex++;
                }
            }
        }
    }

    public int scan(RawYsmModel.RawFace face) {
        int mask = 0;
        boolean valid = false;
        for (int i = 0; i < indexes.length; i++) {
            if (indexes[i] == null) continue;
            valid = true;
            int flags = scan(indexes[i], face, false);
            mask |= flags;
            if ((flags & FLAG_TRANSLUCENT) != 0) results[i] = true;
        }
        return valid ? mask & GEOMETRY_FLAGS : FLAG_VISIBLE;
    }

    private static int scan(AlphaIndex index, RawYsmModel.RawFace face, boolean classifyPasses) {
        float[] uvs = face.uvs;
        float minU = uvs[0], maxU = uvs[0];
        float minV = uvs[1], maxV = uvs[1];
        for (int i = 2; i < uvs.length; i += 2) {
            minU = Math.min(minU, uvs[i]);
            maxU = Math.max(maxU, uvs[i]);
            minV = Math.min(minV, uvs[i + 1]);
            maxV = Math.max(maxV, uvs[i + 1]);
        }
        int flags = index.uniformFlags != 0 ? index.uniformFlags : index.queryUV(minU, maxU, minV, maxV);
        if (!classifyPasses) return flags & GEOMETRY_FLAGS;
        boolean finite = Float.isFinite(minU) && Float.isFinite(maxU) && Float.isFinite(minV) && Float.isFinite(maxV);
        int passes = finite ? index.queryPasses(minU, maxU, minV, maxV) : TextureAlpha.BOTH_PASSES;
        return (flags & GEOMETRY_FLAGS) | passes;
    }

    static final class AlphaIndex {
        private int queryUV(float minU, float maxU, float minV, float maxV) {
            int startX = (int) Math.floor(minU * width + 0.01f);
            int endX = (int) Math.floor(maxU * width - 0.01f);
            if (endX < startX) endX = startX;

            int startY = (int) Math.floor(minV * height + 0.01f);
            int endY = (int) Math.floor(maxV * height - 0.01f);
            if (endY < startY) endY = startY;

            return query(Math.clamp(startX, 0, width - 1), Math.clamp(endX, 0, width - 1),
                    Math.clamp(startY, 0, height - 1), Math.clamp(endY, 0, height - 1));
        }

        private int queryPasses(float minU, float maxU, float minV, float maxV) {
            if (uniformFlags != 0) return uniformFlags & TextureAlpha.BOTH_PASSES;
            // Model textures have one mip level and use nearest/clamp sampling. Include both
            // texels at an exact UV boundary so interpolation rounding cannot drop a pass.
            int startX = (int) Math.floor(Math.nextDown(minU * width));
            int endX = (int) Math.floor(Math.nextUp(maxU * width));
            int startY = (int) Math.floor(Math.nextDown(minV * height));
            int endY = (int) Math.floor(Math.nextUp(maxV * height));
            return query(Math.clamp(startX, 0, width - 1), Math.clamp(endX, 0, width - 1),
                    Math.clamp(startY, 0, height - 1), Math.clamp(endY, 0, height - 1)) & TextureAlpha.BOTH_PASSES;
        }
        private final int width;
        private final int height;
        private final byte[] pixelFlags;
        private final int tileColumns;
        private final int prefixStride;
        private final int[] visiblePrefix;
        private final int[] holePrefix;
        private final int[] translucentPrefix;
        private final int[] opaquePassPrefix;
        private final int[] transparentPassPrefix;
        private final int uniformFlags;
        private final Long2ByteOpenHashMap regions;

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
            byte[] pixels = image.alpha();
            this.tileColumns = (width + TILE_SIZE - 1) / TILE_SIZE;
            int tileRows = (height + TILE_SIZE - 1) / TILE_SIZE;
            this.prefixStride = tileColumns + 1;

            byte[] tileFlags;
            int tileOffset;
            int uniform;
            if (image.classified()) {
                tileFlags = pixels;
                tileOffset = width * height;
                uniform = image.uniformFlags();
            } else {
                tileFlags = new byte[tileColumns * tileRows];
                tileOffset = 0;
                uniform = TextureAlpha.flagsForAlpha(pixels[0] & 0xFF);
                for (int y = 0; y < height; y++) {
                    int tileRowOffset = (y / TILE_SIZE) * tileColumns;
                    int pixelRowOffset = y * width;
                    for (int x = 0; x < width; x++) {
                        byte flags = (byte) TextureAlpha.flagsForAlpha(pixels[pixelRowOffset + x] & 0xFF);
                        if (flags != uniform) uniform = 0;
                        pixels[pixelRowOffset + x] = flags;
                        tileFlags[tileRowOffset + x / TILE_SIZE] |= flags;
                    }
                }
            }

            this.uniformFlags = uniform;
            if (uniform != 0) {
                this.pixelFlags = null;
                this.regions = null;
                this.visiblePrefix = this.holePrefix = this.translucentPrefix = null;
                this.opaquePassPrefix = this.transparentPassPrefix = null;
                return;
            }
            this.pixelFlags = pixels;
            this.regions = new Long2ByteOpenHashMap();

            int prefixSize = prefixStride * (tileRows + 1);
            this.visiblePrefix = new int[prefixSize];
            this.holePrefix = new int[prefixSize];
            this.translucentPrefix = new int[prefixSize];
            this.opaquePassPrefix = new int[prefixSize];
            this.transparentPassPrefix = new int[prefixSize];

            for (int tileY = 0; tileY < tileRows; tileY++) {
                int visibleCount = 0;
                int holeCount = 0;
                int translucentCount = 0;
                int opaquePassCount = 0;
                int transparentPassCount = 0;
                int tileRowOffset = tileY * tileColumns;
                int prefixRowOffset = (tileY + 1) * prefixStride;
                int previousPrefixRowOffset = tileY * prefixStride;

                for (int tileX = 0; tileX < tileColumns; tileX++) {
                    int flags = tileFlags[tileOffset + tileRowOffset + tileX];
                    if ((flags & FLAG_VISIBLE) != 0) visibleCount++;
                    if ((flags & FLAG_HAS_HOLE) != 0) holeCount++;
                    if ((flags & FLAG_TRANSLUCENT) != 0) translucentCount++;
                    if ((flags & TextureAlpha.OPAQUE_PASS) != 0) opaquePassCount++;
                    if ((flags & TextureAlpha.TRANSPARENT_PASS) != 0) transparentPassCount++;

                    int prefixIndex = prefixRowOffset + tileX + 1;
                    visiblePrefix[prefixIndex] = visiblePrefix[previousPrefixRowOffset + tileX + 1] + visibleCount;
                    holePrefix[prefixIndex] = holePrefix[previousPrefixRowOffset + tileX + 1] + holeCount;
                    translucentPrefix[prefixIndex] = translucentPrefix[previousPrefixRowOffset + tileX + 1] + translucentCount;
                    opaquePassPrefix[prefixIndex] = opaquePassPrefix[previousPrefixRowOffset + tileX + 1] + opaquePassCount;
                    transparentPassPrefix[prefixIndex] = transparentPassPrefix[previousPrefixRowOffset + tileX + 1] + transparentPassCount;
                }
            }
        }

        private int query(int startX, int endX, int startY, int endY) {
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
            if (flags == ALL_FLAGS) return flags;

            flags = scanPixels(startX, endX, startY, fullStartY - 1, flags);
            if (flags == ALL_FLAGS) return flags;

            flags = scanPixels(startX, endX, fullEndY, endY, flags);
            if (flags == ALL_FLAGS) return flags;

            flags = scanPixels(startX, fullStartX - 1, fullStartY, fullEndY - 1, flags);
            if (flags == ALL_FLAGS) return flags;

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
            if (prefixCount(opaquePassPrefix, startTileX, endTileX, startTileY, endTileY) > 0) {
                flags |= TextureAlpha.OPAQUE_PASS;
            }
            if (prefixCount(transparentPassPrefix, startTileX, endTileX, startTileY, endTileY) > 0) {
                flags |= TextureAlpha.TRANSPARENT_PASS;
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
                    if (flags == ALL_FLAGS) return flags;
                }
            }
            return flags;
        }

    }
}
