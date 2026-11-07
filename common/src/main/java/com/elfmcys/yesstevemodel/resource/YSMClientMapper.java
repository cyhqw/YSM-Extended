package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.audio.AudioTrackData;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.model.cache.ModelBakeCache;
import com.elfmcys.yesstevemodel.client.ClientModelInfo;
import com.elfmcys.yesstevemodel.compat.oculus.ShadersTextureType;
import com.elfmcys.yesstevemodel.client.gui.custom.AbstractConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.ExtraAnimationButtons;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.CheckboxConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RadioConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RangeConfig;
import com.elfmcys.yesstevemodel.client.model.MainModelData;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationState;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.event.ParticleEventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimation;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.BoneKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.BoneKeyFrameProcessor;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.EasingType;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.RawBoneKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.Vector3v;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.event.EventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.FloatValue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.file.*;
import com.elfmcys.yesstevemodel.geckolib3.util.IInterpolable;
import com.elfmcys.yesstevemodel.geckolib3.util.LinearKeyframeInterpolator;
import com.elfmcys.yesstevemodel.geckolib3.util.TicksInterpolator;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.resource.models.*;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import com.elfmcys.yesstevemodel.util.data.StringMapPair;
import com.elfmcys.yesstevemodel.util.data.StringPair;
import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import org.apache.commons.lang3.tuple.Pair;
import rip.ysm.imagestream.avif.AvifDecoder;
import rip.ysm.imagestream.webp.WebpDecoder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.IntStream;

public class YSMClientMapper {
    private static final ThreadLocal<BuildTextures> BUILD_TEXTURES = new ThreadLocal<>();

    private static final class BuildTextures {
        final List<OuterFileTexture> owned = new ArrayList<>();
        final Map<RawYsmModel.RawTexture, OuterFileTexture> textures = new IdentityHashMap<>();
        final Map<OuterFileTexture, TranslucencyScanner.AlphaIndex> alpha = new IdentityHashMap<>();
        final Set<RawYsmModel.RawTexture> sharedSources = Collections.newSetFromMap(new IdentityHashMap<>());
        final Set<OuterFileTexture> sharedTextures = Collections.newSetFromMap(new IdentityHashMap<>());

        BuildTextures(RawYsmModel raw) {
            Set<RawYsmModel.RawTexture> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            remember(raw.mainEntity.textures.values(), seen);
            for (var sub : raw.projectiles) remember(sub.textures.values(), seen);
            for (var sub : raw.vehicles) remember(sub.textures.values(), seen);
        }

        private void remember(Collection<RawYsmModel.RawTexture> sources, Set<RawYsmModel.RawTexture> seen) {
            for (var source : sources) if (!seen.add(source)) sharedSources.add(source);
        }
    }

    public static class TranslucencyScanner {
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

        private TranslucencyScanner(AlphaIndex[] indexes, int expectedCount) {
            this.indexes = indexes;
            this.results = new boolean[Math.max(expectedCount, indexes.length)];
        }

        public TranslucencyScanner fork(int expectedCount) {
            return new TranslucencyScanner(indexes, expectedCount);
        }

        public boolean[] getResults() {
            return results;
        }

        private boolean isCacheable() {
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
                hasTranslucent |= (flags & FLAG_TRANSLUCENT) != 0;

                if (hasTranslucent) results[i] = true;
            }

            if (!hasValidImage) return FLAG_VISIBLE;

            int mask = 0;
            if (hasVisible) mask |= FLAG_VISIBLE;
            if (hasHole) mask |= FLAG_HAS_HOLE;
            if (hasTranslucent) mask |= FLAG_TRANSLUCENT;
            return mask;
        }

        private static final class AlphaIndex {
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

            private AlphaIndex(OuterFileTexture.AlphaData image) {
                this.width = image.width();
                this.height = image.height();
                this.pixelFlags = image.alpha();
                this.tileColumns = (width + TILE_SIZE - 1) / TILE_SIZE;
                int tileRows = (height + TILE_SIZE - 1) / TILE_SIZE;
                this.prefixStride = tileColumns + 1;

                byte[] tileFlags = new byte[tileColumns * tileRows];
                int uniform = flagsForAlpha(pixelFlags[0] & 0xFF);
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
                        int flags = tileFlags[tileRowOffset + tileX];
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

    private static BufferedImage decodeToImage(byte[] data, int imageFormat, int width, int height) {
        if (data == null || data.length == 0) {
            return null;
        }

        if (imageFormat == 0) {
            imageFormat = YSMFolderDeserializer.detectFormat(data);
            if (imageFormat == 0) {
                imageFormat = 1;
            }
        }

        try {
            if (imageFormat == -1) {
                if (width > 0 && height > 0 && data.length >= width * height * 4) {
                    BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                    int[] pixels = new int[width * height];
                    for (int i = 0; i < pixels.length; i++) {
                        int r = data[i * 4] & 0xFF;
                        int g = data[i * 4 + 1] & 0xFF;
                        int b = data[i * 4 + 2] & 0xFF;
                        int a = data[i * 4 + 3] & 0xFF;
                        pixels[i] = (a << 24) | (r << 16) | (g << 8) | b;
                    }
                    img.setRGB(0, 0, width, height, pixels, 0, width);
                    return img;
                } else throw new RuntimeException("Invalid RGBA texture");
            } else {
                switch (imageFormat) {
                    case 1:
                    case 2:
                    case 3:
                        return ImageIO.read(new ByteArrayInputStream(data));
                    case 4: return new WebpDecoder().read(data);
                    case 5: return new AvifDecoder().read(data);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    private static byte[] encodeToPng(BufferedImage img, byte[] fallbackData) {
        if (img != null) {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ImageIO.write(img, "png", baos);
                return baos.toByteArray();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return fallbackData;
    }

    public static byte[] toPng(byte[] data, int imageFormat, int width, int height) {
        if (imageFormat == 2) {
            return data;
        }
        BufferedImage img = decodeToImage(data, imageFormat, width, height);
        return encodeToPng(img, data);
    }

    public static OuterFileTexture toTexture(byte[] data, int imageFormat, int width, int height) {
        OuterFileTexture texture = new OuterFileTexture(data, imageFormat, width, height);
        BuildTextures building = BUILD_TEXTURES.get();
        if (building != null) building.owned.add(texture);
        return texture;
    }

    private static OuterFileTexture toTextureWithPbr(RawYsmModel.RawTexture raw) {
        BuildTextures building = BUILD_TEXTURES.get();
        if (building != null && building.textures.containsKey(raw)) return building.textures.get(raw);
        OuterFileTexture texture = toTexture(raw.data, raw.imageFormat, raw.width, raw.height);
        Map<ShadersTextureType, OuterFileTexture> suffixTextures = new LinkedHashMap<>();
        for (RawYsmModel.RawTexture.SubTexture sub : raw.subTextures) {
            if (sub.data == null) continue;
            if (sub.specularType == 1) {
                suffixTextures.put(ShadersTextureType.NORMAL, toTexture(sub.data, sub.imageFormat, sub.width, sub.height));
            } else if (sub.specularType == 2) {
                suffixTextures.put(ShadersTextureType.SPECULAR, toTexture(sub.data, sub.imageFormat, sub.width, sub.height));
            }
        }
        texture.setSuffixTextures(suffixTextures);
        if (building != null) {
            building.textures.put(raw, texture);
            if (building.sharedSources.contains(raw)) building.sharedTextures.add(texture);
        }
        return texture;
    }

    public static ClientModelInfo buildParsedBundle(RawYsmModel raw, String modelId) {
        return buildParsedBundle(raw, modelId, null);
    }

    public static ClientModelInfo buildParsedBundle(RawYsmModel raw, String modelId, String revision) {
        return buildParsedBundle(raw, modelId, revision, null);
    }

    public static ClientModelInfo buildParsedBundle(RawYsmModel raw, String modelId, String revision, String preferredTexture) {
        Vector3v.beginConstantPooling();
        BuildTextures previousTextures = BUILD_TEXTURES.get();
        BuildTextures textures = new BuildTextures(raw);
        BUILD_TEXTURES.set(textures);
        boolean completed = false;
        long started = System.nanoTime();
        try (var expressions = ModelExpressionParser.begin();
             var cache = ModelBakeCache.open(revision == null ? null : LocalModelRepository.CACHE_INTERNAL, revision)) {
            Map<String, OuterFileTexture> mainTextures = new LinkedHashMap<>();
            for (var rt : raw.mainEntity.textures.values()) mainTextures.put(rt.name, toTextureWithPbr(rt));
            int textureCount = Math.max(1, mainTextures.size());
            var cachedMain = cache.get("main", raw.mainEntity.mainModel, textureCount);
            var cachedArm = raw.mainEntity.armModel == null ? null : cache.get("arm", raw.mainEntity.armModel, textureCount);
            boolean scanMain = cachedMain == null && raw.mainEntity.mainModel != null;
            boolean scanArm = cachedArm == null && raw.mainEntity.armModel != null;
            OuterFileTexture selected = mainTextures.get(preferredTexture);
            if (selected == null) selected = mainTextures.get(raw.properties.defaultTexture);
            if (selected == null && !mainTextures.isEmpty()) selected = mainTextures.values().iterator().next();
            if (selected != null) selected.prepareAsync();
            TranslucencyScanner analyzed = scanMain || scanArm
                    ? analyzeTextures(mainTextures.values(), selected, textureCount) : null;
            boolean cacheable = analyzed == null || analyzed.isCacheable();
            TranslucencyScanner mainScanner = scanMain ? analyzed : null;
            TranslucencyScanner armScanner = scanArm ? analyzed.fork(textureCount) : null;
            ModelLoadCheckpoint.check();
            long texturesReady = System.nanoTime();

            GeometryDescription context = buildContext(raw.mainEntity.mainModel);
            GeoModel mainMesh = buildPreparedMesh(raw.mainEntity.mainModel, context, textureCount, mainScanner,
                    raw.properties.allCutout, cache, "main", cachedMain, cacheable);
            GeoModel armMesh = raw.mainEntity.armModel == null ? mainMesh
                    : buildPreparedMesh(raw.mainEntity.armModel, context, textureCount, armScanner,
                            raw.properties.allCutout, cache, "arm", cachedArm, cacheable);
            ModelLoadCheckpoint.check();
            long geometryReady = System.nanoTime();

            Map<String, AnimationFile> animations = new LinkedHashMap<>();
            for (var entry : raw.mainEntity.animationFiles.entrySet()) {
                animations.put(entry.getKey(), new AnimationFile(buildAnimations(entry.getValue(), raw.properties.mergeMultilineExpr)));
            }
            List<AnimationControllerFile> controllers = new ArrayList<>();
            for (var file : raw.mainEntity.animationControllerFiles) {
                var controllerMap = buildControllers(file.controllers, raw.properties.mergeMultilineExpr);
                if (!controllerMap.isEmpty()) controllers.add(new AnimationControllerFile(controllerMap));
            }
            ModelLoadCheckpoint.check();
            long animationsReady = System.nanoTime();
            MainModelData mainModelData = new MainModelData(new GeoModel[]{mainMesh, armMesh}, animations,
                    controllers.toArray(new AnimationControllerFile[0]), buildTextureMap(mainTextures));
            ModelExtraResourcesFile extraResources = buildExtraResources(raw);
            ModelLoadCheckpoint.check();
            long resourcesReady = System.nanoTime();
            ProjectileModelFiles[] projectiles = buildExtraItemModels(raw, context, raw.properties.mergeMultilineExpr, cache);
            VehicleModelFiles[] vehicles = buildExtraEntityModels(raw, context, raw.properties.mergeMultilineExpr, cache);

            Map<String, OuterFileTexture> avatars = new LinkedHashMap<>();
            for (var author : raw.metadata.authors) {
                var avatar = author.avatarImage;
                if (avatar != null) avatars.put(avatar.name, toTexture(avatar.data, avatar.format, avatar.width, avatar.height));
            }
            ClientModelInfo result = new ClientModelInfo(mainModelData, projectiles, vehicles, extraResources,
                    buildModelInfo(raw), avatars, buildExtraTextures(raw));
            YesSteveModel.LOGGER.info("[YSM Load] {} build stages: textures/alpha={}ms, geometry={}ms, animations={}ms, resources={}ms, submodels/metadata={}ms, bakedHits={}",
                    modelId, (texturesReady - started) / 1_000_000, (geometryReady - texturesReady) / 1_000_000,
                    (animationsReady - geometryReady) / 1_000_000, (resourcesReady - animationsReady) / 1_000_000,
                    (System.nanoTime() - resourcesReady) / 1_000_000, cache.hits());
            completed = true;
            return result;
        } finally {
            if (!completed) textures.owned.forEach(OuterFileTexture::discardPreparedImage);
            if (previousTextures == null) BUILD_TEXTURES.remove();
            else BUILD_TEXTURES.set(previousTextures);
            Vector3v.endConstantPooling();
        }
    }

    static TranslucencyScanner analyzeTextures(Collection<OuterFileTexture> textures, OuterFileTexture preferred,
                                              int textureCount) {
        BuildTextures building = BUILD_TEXTURES.get();
        Map<OuterFileTexture, TranslucencyScanner.AlphaIndex> analyzed = new IdentityHashMap<>();
        if (building != null) {
            for (var texture : textures) {
                if (building.alpha.containsKey(texture)) analyzed.put(texture, building.alpha.get(texture));
            }
        }
        List<OuterFileTexture> pending = new ArrayList<>();
        Set<OuterFileTexture> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        if (preferred != null && textures.contains(preferred)) {
            preferred.prepareAsync();
            if (!analyzed.containsKey(preferred)) {
                pending.add(preferred);
                seen.add(preferred);
            }
        }
        for (var texture : textures) {
            if (!analyzed.containsKey(texture) && seen.add(texture)) pending.add(texture);
        }
        for (int i = 0; i < pending.size(); i++) {
            ModelLoadCheckpoint.check();
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException("Model texture analysis interrupted");
            // Two decode workers plus the consuming model worker. Refused reservations are retried as the window advances.
            for (int next = i; next < Math.min(i + 3, pending.size()); next++) pending.get(next).prepareAsync();
            OuterFileTexture texture = pending.get(i);
            try {
                analyzed.put(texture, new TranslucencyScanner.AlphaIndex(texture.analyzeAlpha(texture == preferred)));
            } catch (Exception error) {
                if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException("Model texture analysis interrupted");
                analyzed.put(texture, null);
                YesSteveModel.LOGGER.warn("[YSM Load] Texture alpha analysis failed", error);
            }
        }
        // Only cross-part references need build-scoped indices; one-off submodel alpha can be collected immediately.
        if (building != null) {
            analyzed.forEach((texture, index) -> {
                if (building.sharedTextures.contains(texture)) building.alpha.put(texture, index);
            });
        }
        // Decode priority must not change skin indices used by geometry and the texture selector.
        var indexes = textures.stream().map(analyzed::get).toArray(TranslucencyScanner.AlphaIndex[]::new);
        return new TranslucencyScanner(indexes, textureCount);
    }

    private static GeoModel buildPreparedMesh(RawYsmModel.RawGeometry raw, GeometryDescription context, int textureCount,
                                             TranslucencyScanner scanner, boolean allCutout, ModelBakeCache.Session cache,
                                             String name, ModelBakeCache.Geometry previous, boolean cacheable) {
        var next = previous == null && raw != null && cacheable ? new ModelBakeCache.Geometry(raw, textureCount) : null;
        ModelLoadCheckpoint.check();
        GeoModel mesh = buildMesh(raw, context, textureCount, scanner, allCutout, previous, next);
        if (next != null) cache.put(name, next);
        return mesh;
    }

    private static GeoModel buildMesh(RawYsmModel.RawGeometry rawGeo, GeometryDescription context, int textureCount,
                                      TranslucencyScanner scanner, boolean allCutout) {
        return buildMesh(rawGeo, context, textureCount, scanner, allCutout, null, null);
    }

    private static GeoModel buildMesh(RawYsmModel.RawGeometry rawGeo, GeometryDescription context, int textureCount,
                                      TranslucencyScanner scanner, boolean allCutout,
                                      ModelBakeCache.Geometry previous, ModelBakeCache.Geometry next) {
        if (rawGeo == null || rawGeo.bones.isEmpty()) {
            return buildMesh(new GeoBone[0], Map.of(), context, new boolean[Math.max(1, textureCount)]);
        }
        GeoBone[] geoBones = new GeoBone[rawGeo.bones.size()];
        List<GeoModel.BakedBone> bakedBones = new ArrayList<>(geoBones.length);
        Map<String, String> parentMap = new HashMap<>(geoBones.length);
        Map<String, Integer> boneIndices = new HashMap<>(geoBones.length);
        int boneIndex = 0, cubeIndex = 0, faceIndex = 0;
        for (var rb : rawGeo.bones) {
            parentMap.put(rb.name, rb.parentName);
            boneIndices.putIfAbsent(rb.name, boneIndex);
            geoBones[boneIndex++] = new GeoBone(rb.name, false, false, false,
                    rb.pivot[0], rb.pivot[1], rb.pivot[2], rb.rotation[0], rb.rotation[1], rb.rotation[2]);
            var bb = new GeoModel.BakedBone();
            bb.name = rb.name;
            bb.glow = rb.name.startsWith("ysmGlow");
            bb.pivotX = rb.pivot[0]; bb.pivotY = rb.pivot[1]; bb.pivotZ = rb.pivot[2];
            bb.rotX = rb.rotation[0]; bb.rotY = rb.rotation[1]; bb.rotZ = rb.rotation[2];
            boolean forceCull = allCutout;
            for (var rc : rb.cubes) {
                var bc = new GeoModel.BakedCube();
                boolean cubeHasHole = false;
                for (var rf : rc.faces) {
                    int state = previous != null ? previous.faces[faceIndex]
                            : scanner != null ? scanner.scan(rf) : TranslucencyScanner.FLAG_VISIBLE;
                    if (next != null) next.faces[faceIndex] = (byte) state;
                    faceIndex++;
                    if ((state & TranslucencyScanner.FLAG_VISIBLE) == 0) continue;
                    if (previous == null) {
                        cubeHasHole |= (state & TranslucencyScanner.FLAG_HAS_HOLE) != 0;
                        if (!forceCull && isNegativeSizedFace(rf)) forceCull = true;
                    }
                    var bq = new GeoModel.BakedQuad();
                    bq.isTranslucent = (state & TranslucencyScanner.FLAG_TRANSLUCENT) != 0;
                    System.arraycopy(rf.normal, 0, bq.normal, 0, 3);
                    for (int vertex = 0; vertex < 4; vertex++) {
                        System.arraycopy(rf.positions[vertex], 0, bq.positions, vertex * 3, 3);
                        bq.uvs[vertex * 2] = rf.u[vertex];
                        bq.uvs[vertex * 2 + 1] = rf.v[vertex];
                    }
                    bc.quads.add(bq);
                }
                if (previous != null) {
                    bc.cullable = previous.culled[cubeIndex] != 0;
                } else if (!bc.quads.isEmpty()) {
                    // Test only facts that can still change the routing, preserving the original shell.
                    bc.cullable = forceCull || (!cubeHasHole && bc.quads.size() >= 5)
                            || CubeFaceCulling.hasInvertedFaces(rc)
                            || (!cubeHasHole && bc.quads.size() > 1 && isZeroThickness(bc));
                }
                if (next != null) next.culled[cubeIndex] = (byte) (bc.cullable ? 1 : 0);
                cubeIndex++;
                if (!bc.quads.isEmpty()) bb.cubes.add(bc);
            }
            bakedBones.add(bb);
        }
        for (int i = 0; i < bakedBones.size(); i++) {
            var bone = bakedBones.get(i);
            if (previous != null) {
                bone.parentIdx = previous.parents[i];
                bone.partMask = previous.partMasks[i];
            } else {
                String parent = parentMap.get(bone.name);
                bone.parentIdx = parent == null || parent.isEmpty() ? -1 : boneIndices.getOrDefault(parent, -1);
                if (bone.name.equals("LeftArm")) bone.partMask = 1;
                else if (bone.name.equals("RightArm")) bone.partMask = 2;
                else if (bone.name.equals("Background")) bone.partMask = 3;
                else if (bone.parentIdx != -1) bone.partMask = bakedBones.get(bone.parentIdx).partMask;
                if (next != null) {
                    next.parents[i] = bone.parentIdx;
                    next.partMasks[i] = bone.partMask;
                }
            }
        }
        boolean[] translucent = previous != null ? previous.translucent.clone()
                : scanner != null ? scanner.getResults() : new boolean[Math.max(1, textureCount)];
        if (next != null) System.arraycopy(translucent, 0, next.translucent, 0, translucent.length);
        GeoModel mesh = buildMesh(geoBones, parentMap, context, translucent);
        mesh.bakedBones = bakedBones;
        return mesh;
    }

    private static boolean isZeroThickness(GeoModel.BakedCube cube) {
        float[] normal = cube.quads.getFirst().normal;
        float[] base = cube.quads.getFirst().positions;
        for (var quad : cube.quads) {
            for (int i = 0; i < 4; i++) {
                int offset = i * 3;
                float dx = quad.positions[offset] - base[0];
                float dy = quad.positions[offset + 1] - base[1];
                float dz = quad.positions[offset + 2] - base[2];
                if (Math.abs(dx * normal[0] + dy * normal[1] + dz * normal[2]) > 1e-3f) return false;
            }
        }
        return true;
    }

    private static Map<String, Animation> buildAnimations(RawYsmModel.RawAnimationFile animFile, boolean mergeMultilineExpr) {
        Map<String, Animation> result = new LinkedHashMap<>();
        for (RawYsmModel.RawAnimation ra : animFile.animations.values()) {
            ILoopType loopMode = ILoopType.EDefaultLoopTypes.PLAY_ONCE;
            if (ra.loopMode == 1) loopMode = ILoopType.EDefaultLoopTypes.LOOP;
            else if (ra.loopMode == 3) loopMode = ILoopType.EDefaultLoopTypes.HOLD_ON_LAST_FRAME;

            List<BoneAnimation> boneAnims = new ArrayList<>(ra.boneAnimations.size());
            for (RawYsmModel.RawBoneAnimation rba : ra.boneAnimations) {
                List<BoneKeyFrame> rotFrames = parseKeyframes(rba.rotation, true);
                List<BoneKeyFrame> posFrames = parseKeyframes(rba.position, false);
                List<BoneKeyFrame> scaleFrames = parseKeyframes(rba.scale, false);
                boneAnims.add(new BoneAnimation(rba.boneName, rotFrames, posFrames, scaleFrames));
            }

            List<EventKeyFrame<String>> soundEffects = new ArrayList<>();
            for (RawYsmModel.RawSoundEffect rse : ra.soundEffects) {
                soundEffects.add(new EventKeyFrame<>(rse.timestamp * 20.0f, rse.effectName));
            }

            List<EventKeyFrame<IValue[]>> timelineEvents = new ArrayList<>();
            for (RawYsmModel.RawTimelineEvent rte : ra.timelineEvents) {
                List<IValue> values = parse(rte.events, mergeMultilineExpr);
                timelineEvents.add(new EventKeyFrame<>(rte.timestamp * 20.0f, values.toArray(new IValue[0])));
            }

            IValue blendWeight;
            if (ra.blendWeight instanceof Float)
                blendWeight = new FloatValue((Float) ra.blendWeight);
            else if (ra.blendWeight instanceof String)
                try {
                    blendWeight = parse((String) ra.blendWeight);
                } catch (Exception e) {
                    blendWeight = null;
                }
            else blendWeight = null;

            Animation anim = new Animation(ra.name, ra.length * 20.0f, loopMode, blendWeight, null, null, null, boneAnims.toArray(new BoneAnimation[0]), soundEffects.toArray(new EventKeyFrame[0]), new ParticleEventKeyFrame[0], timelineEvents.toArray(new EventKeyFrame[0]));
            result.put(ra.name, anim);
        }
        return result;
    }

    private static List<BoneKeyFrame> parseKeyframes(List<RawYsmModel.RawKeyframe> frames, boolean isRotation) {
        if (frames.isEmpty()) return List.of();
        List<RawBoneKeyFrame> builders = new ArrayList<>(frames.size());
        for (RawYsmModel.RawKeyframe rk : frames) {
            RawBoneKeyFrame builder = new RawBoneKeyFrame();
            builder.startTick = rk.timestamp * 20.0f;
            builder.easingType = rk.interpolationMode == 2 ? EasingType.CATMULLROM : EasingType.LINEAR;
            builder.contiguous = !rk.hasPreData;

            if (rk.hasPreData) {
                assignToBuilder(builder, rk.preData, true);
                assignToBuilder(builder, rk.postData, false);
            } else {
                assignToBuilder(builder, rk.postData, true);
            }
            builders.add(builder);
        }
        return BoneKeyFrameProcessor.process(builders, isRotation);
    }

    private static void assignToBuilder(RawBoneKeyFrame builder, Object[] data, boolean isPre) {
        for (int axis = 0; axis < 3; axis++) {
            double dVal = 0.0;
            IValue iVal = null;
            Object val = data[axis];
            if (val instanceof Float) dVal = (Float) val;
            else if (val instanceof String) {
                try {
                    iVal = parse((String) val);
                } catch (Exception ignore) {
                }
            }
            if (isPre) {
                if (axis == 0) {
                    builder.preX = dVal;
                    builder.preXValue = iVal;
                } else if (axis == 1) {
                    builder.preY = dVal;
                    builder.preYValue = iVal;
                } else if (axis == 2) {
                    builder.preZ = dVal;
                    builder.preZValue = iVal;
                }
            } else {
                if (axis == 0) {
                    builder.postX = dVal;
                    builder.postXValue = iVal;
                } else if (axis == 1) {
                    builder.postY = dVal;
                    builder.postYValue = iVal;
                } else if (axis == 2) {
                    builder.postZ = dVal;
                    builder.postZValue = iVal;
                }
            }
        }
    }

    private static Map<String, AnimationController> buildControllers(Map<String, RawYsmModel.RawAnimationController> rawControllers, boolean mergeMultilineExpr) {
        Map<String, AnimationController> result = new LinkedHashMap<>();
        for (RawYsmModel.RawAnimationController rac : rawControllers.values()) {
            List<AnimationState> states = new ArrayList<>();
            for (RawYsmModel.RawControllerState rs : rac.states) {
                List<Pair<String, IValue>> animations = new ArrayList<>();
                for (Map.Entry<String, String> e : rs.animations) {
                    IValue blend = null;
                    if (!e.getValue().isEmpty()) {
                        try {
                            blend = parse(e.getValue());
                        } catch (Exception ignore) {
                        }
                    }
                    animations.add(Pair.of(e.getKey(), blend));
                }

                List<Pair<String, IValue>> transitions = new ArrayList<>();
                for (Map.Entry<String, String> e : rs.transitions) {
                    IValue condition = parse(e.getValue());
                    transitions.add(Pair.of(e.getKey(), condition));
                }

                List<IValue> onEntry = parse(rs.onEntry, mergeMultilineExpr);
                List<IValue> onExit = parse(rs.onExit, mergeMultilineExpr);

                IInterpolable blendTransition;
                if (!rs.blendTransitions.isEmpty()) {
                    float[] keys = new float[rs.blendTransitions.size()];
                    float[] values = new float[rs.blendTransitions.size()];
                    int i = 0;
                    for (Map.Entry<Float, Float> e : rs.blendTransitions.entrySet()) {
                        keys[i] = e.getKey();
                        values[i] = e.getValue();
                        i++;
                    }
                    blendTransition = new LinearKeyframeInterpolator(keys, values);
                } else {
                    blendTransition = new TicksInterpolator(rs.blendTransitionValue);
                }

                states.add(new AnimationState(rs.name, animations.toArray(new Pair[0]), transitions.toArray(new Pair[0]), rs.soundEffects.toArray(new String[0]), onEntry.toArray(new IValue[0]), onExit.toArray(new IValue[0]), blendTransition, rs.blendViaShortestPath));
            }
            result.put(rac.animationName,
                    new AnimationController(
                            rac.initialState.isEmpty() ? "default" : rac.initialState,
                            states.toArray(new AnimationState[0])
                    )
            );
        }
        return result;
    }

    public static ServerModelInfo buildModelInfo(RawYsmModel raw/*, String modelId*/) {
        return YSMServerMapper.buildModelInfo(raw);
    }

    public static ServerModelInfo buildModelInfo(RawYsmModel raw, MainModelInfo stats) {
        return YSMServerMapper.buildModelInfo(raw, stats);
    }

    private static ModelExtraResourcesFile buildExtraResources(RawYsmModel raw) {
        Map<String, AudioTrackData> sounds = new LinkedHashMap<>();
        for (Map.Entry<String, RawYsmModel.RawDataFile> entry : raw.soundFiles.entrySet()) {
            String name = entry.getKey();
            byte[] data = entry.getValue().data;
            AudioTrackData track = AudioTrackData.fromOwnedOgg(data);
            if (track != null) sounds.put(name, track);
        }

        Map<String, IValue> functions = new LinkedHashMap<>();
        for (Map.Entry<String, RawYsmModel.RawDataFile> entry : raw.functionFiles.entrySet()) {
            String name = entry.getKey();
            byte[] data = entry.getValue().data;
            String molangScript = new String(data, StandardCharsets.UTF_8);
            try {
                functions.put(name, parseMolang(molangScript, true));
            } catch (Exception e) {
            }
        }

        Map<String, Map<String, String>> translations = new LinkedHashMap<>();
        for (Map.Entry<String, RawYsmModel.RawLanguageFile> entry : raw.languageFiles.entrySet()) {
            translations.put(entry.getKey(), entry.getValue().data);
        }

        return new ModelExtraResourcesFile(sounds, functions, translations);
    }

    private static ProjectileModelFiles[] buildExtraItemModels(RawYsmModel raw, GeometryDescription context,
                                                                boolean mergeMultilineExpr, ModelBakeCache.Session cache) {
        ProjectileModelFiles[] result = new ProjectileModelFiles[raw.projectiles.size()];
        for (int i = 0; i < result.length; i++) {
            SubEntityData data = buildSubEntity(raw.projectiles.get(i), context, mergeMultilineExpr, cache, "projectile/" + i);
            result[i] = new ProjectileModelFiles(data.matches, data.mesh, data.animations, data.controllers, data.texture);
        }
        return result;
    }

    private static VehicleModelFiles[] buildExtraEntityModels(RawYsmModel raw, GeometryDescription context,
                                                               boolean mergeMultilineExpr, ModelBakeCache.Session cache) {
        VehicleModelFiles[] result = new VehicleModelFiles[raw.vehicles.size()];
        for (int i = 0; i < result.length; i++) {
            SubEntityData data = buildSubEntity(raw.vehicles.get(i), context, mergeMultilineExpr, cache, "vehicle/" + i);
            result[i] = new VehicleModelFiles(data.matches, data.mesh, data.animations, data.controllers, data.texture);
        }
        return result;
    }

    private record SubEntityData(String[] matches, GeoModel mesh, AnimationFile animations,
                                 AnimationControllerFile controllers, OuterFileTexture texture) {}

    private static SubEntityData buildSubEntity(RawYsmModel.RawSubEntity sub, GeometryDescription context,
                                                boolean mergeMultilineExpr, ModelBakeCache.Session cache, String key) {
        ModelLoadCheckpoint.check();
        int textureCount = Math.max(1, sub.textures.size());
        var baked = cache.get(key, sub.model, textureCount);
        List<OuterFileTexture> textures = new ArrayList<>(sub.textures.size());
        for (var texture : sub.textures.values()) textures.add(toTextureWithPbr(texture));
        OuterFileTexture texture = textures.isEmpty() ? null : textures.getFirst();
        TranslucencyScanner scanner = null;
        boolean cacheable = true;
        if (baked == null && sub.model != null && !textures.isEmpty()) {
            scanner = analyzeTextures(textures, texture, textureCount);
            cacheable = scanner.isCacheable();
        }
        GeoModel mesh = buildPreparedMesh(sub.model, context, textureCount, scanner, false, cache, key, baked, cacheable);
        ModelLoadCheckpoint.check();
        Map<String, Animation> animations = new LinkedHashMap<>();
        for (var file : sub.animationFiles.values()) animations.putAll(buildAnimations(file, mergeMultilineExpr));
        Map<String, AnimationController> controllers = new LinkedHashMap<>();
        if (sub.animationControllerFiles != null) {
            for (var file : sub.animationControllerFiles) {
                if (file.controllers != null) controllers.putAll(buildControllers(file.controllers, mergeMultilineExpr));
            }
        }
        String[] matches = sub.matchIds != null && sub.matchIds.length > 0 ? sub.matchIds : new String[]{"unknown"};
        return new SubEntityData(matches, mesh, new AnimationFile(animations), new AnimationControllerFile(controllers), texture);
    }

    private static Map<String, OuterFileTexture> buildExtraTextures(RawYsmModel raw) {
        Map<String, OuterFileTexture> result = new LinkedHashMap<>();
        for (RawYsmModel.RawImage img : raw.properties.backgroundImages) {
            if (img.name != null && !img.name.isEmpty()) {
                result.put(img.name, toTexture(img.data, img.format, img.width, img.height));
            }
        }
        return result;
    }

    public static List<IValue> parse(List<String> array, boolean mergeMultilineExpr) {
        if (array.isEmpty()) return List.of();
        List<IValue> values = new ArrayList<>();

        if (!mergeMultilineExpr) {
            for (String expr : array) values.add(parse(expr));
            return values;
        }

        try {
            StringBuilder parserText = new StringBuilder();

            for (int i = 0; i < array.size(); i++) {
                parserText.append(array.get(i));
                if (i < array.size() - 1) {
                    parserText.append("\n");
                }
            }

            values.add(parse(parserText.toString()));
        } catch (Throwable ex) {
            values.add(FloatValue.ZERO);
        }
        return values;
    }

    public static IValue parse(String str) {
        try {
            return parseMolang(str, false);
        } catch (Throwable ex) {
            return FloatValue.ZERO;
        }
    }

    private static IValue parseMolang(String expression, boolean script) {
        return ModelExpressionParser.parse(expression, script);
    }

    private static String[] buildPath(String targetBone, Map<String, String> parentMap) {
        if (!parentMap.containsKey(targetBone)) {
            return new String[0];
        }
        List<String> path = new ArrayList<>();
        String current = targetBone;
        while (current != null && !current.isEmpty()) {
            path.add(current);
            current = parentMap.get(current);
        }
        Collections.reverse(path);
        return path.toArray(new String[0]);
    }

    private static String[][] buildBoneNameArrays(Map<String, String> parentMap) {
        String[][] arrays = new String[35][];

        // 模型骨骼大全
        String[] targetLocators = new String[]{
                "LeftHandLocator",
                "RightHandLocator",
                "ElytraLocator",
                "PistolLocator",
                "RifleLocator",
                "LeftWaistLocator",
                "RightWaistLocator",
                "LeftShoulderLocator",
                "RightShoulderLocator",
                "BladeLocator",
                "SheathLocator",
                "Head",
                "BackpackLocator",
                "LeftHandLocator2",
                "LeftHandLocator3",
                "LeftHandLocator4",
                "LeftHandLocator5",
                "LeftHandLocator6",
                "LeftHandLocator7",
                "LeftHandLocator8",
                "RightHandLocator2",
                "RightHandLocator3",
                "RightHandLocator4",
                "RightHandLocator5",
                "RightHandLocator6",
                "RightHandLocator7",
                "RightHandLocator8",
                "PassengerLocator",
                "PassengerLocator2",
                "PassengerLocator3",
                "PassengerLocator4",
                "PassengerLocator5",
                "PassengerLocator6",
                "PassengerLocator7",
                "PassengerLocator8"
        };

        for (int i = 0; i < arrays.length; i++) {
            if (targetLocators[i] != null && !targetLocators[i].isEmpty()) {
                arrays[i] = buildPath(targetLocators[i], parentMap);
            } else {
                arrays[i] = new String[0];
            }
        }

        return arrays;
    }

    public static GeoModel buildMesh(GeoBone[] bones, Map<String, String> parentMap, GeometryDescription context, boolean[] translucencyArray) {
        String[][] boneNameArrays = buildBoneNameArrays(parentMap);
        boolean[] flags = new boolean[]{parentMap.containsKey("LeftArm"), parentMap.containsKey("RightArm"), parentMap.containsKey("Background")};
        return new GeoModel(bones, boneNameArrays, flags, context, translucencyArray);
    }

    public static OrderedStringMap<String, OuterFileTexture> buildTextureMap(Map<String, OuterFileTexture> textures) {
        if (textures.isEmpty()) {
            return new OrderedStringMap<>(new String[0], new OuterFileTexture[0]);
        }
        String[] keys = textures.keySet().toArray(new String[0]);
        OuterFileTexture[] values = textures.values().toArray(new OuterFileTexture[0]);
        return new OrderedStringMap<>(keys, values);
    }

    public static GeometryDescription buildContext(RawYsmModel.RawGeometry model) {
        return new GeometryDescription(
                model.identifier,
                model.textureWidth, // default texture width ratio
                model.textureHeight, // default texture height ratio
                model.visibleBoundsWidth, // offset X
                model.visibleBoundsHeight, // offset Y
                IntStream.range(0, model.visibleBoundsOffset.length)
                        .mapToDouble(i -> model.visibleBoundsOffset[i])
                        .toArray()
        );
    }

    private static boolean isNegativeSizedFace(RawYsmModel.RawFace f) {
        float[] p0 = f.positions[0];
        float[] p1 = f.positions[1];
        float[] p2 = f.positions[2];

        float ax = p1[0] - p0[0];
        float ay = p1[1] - p0[1];
        float az = p1[2] - p0[2];

        float bx = p2[0] - p0[0];
        float by = p2[1] - p0[1];
        float bz = p2[2] - p0[2];

        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;

        float len2 = nx * nx + ny * ny + nz * nz;
        if (len2 <= 1e-10f) {
            float[] p3 = f.positions[3];

            bx = p3[0] - p0[0];
            by = p3[1] - p0[1];
            bz = p3[2] - p0[2];

            nx = ay * bz - az * by;
            ny = az * bx - ax * bz;
            nz = ax * by - ay * bx;

            len2 = nx * nx + ny * ny + nz * nz;
            if (len2 <= 1e-10f) {
                return false;
            }
        }

        float dot = nx * f.normal[0] + ny * f.normal[1] + nz * f.normal[2];
        return dot < -1e-5f;
    }
}
