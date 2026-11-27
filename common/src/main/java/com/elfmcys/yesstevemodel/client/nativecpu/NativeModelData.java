package com.elfmcys.yesstevemodel.client.nativecpu;

import com.elfmcys.yesstevemodel.resource.PreprocessedModel;
import com.elfmcys.yesstevemodel.resource.ModelPreprocessing;
import com.elfmcys.yesstevemodel.model.ModelLoadProfiler;
import com.elfmcys.yesstevemodel.model.cache.CachedModelReader;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.security.YsmCrypt;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;

import java.util.AbstractMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Decodes assembly tables, never the original model format or one object per source face. */
final class NativeModelData {
    private static final int MAGIC = 0x594d5031;
    private static final Gson GSON = new GsonBuilder()
            .registerTypeHierarchyAdapter(Map.Entry.class, (JsonDeserializer<Map.Entry<String, String>>) (json, type, context) -> {
                JsonObject entry = json.getAsJsonObject();
                return new AbstractMap.SimpleImmutableEntry<>(entry.get("key").getAsString(), entry.get("value").getAsString());
            }).create();

    private NativeModelData() {}

    static PreprocessedModel decode(byte[] bytes) {
        return decode(bytes, null, 0);
    }

    static PreprocessedModel decode(byte[] bytes, Supplier<byte[]> cacheBodySource, long retainedSourceBytes) {
        try (YSMByteBuf reader = new YSMByteBuf(Unpooled.wrappedBuffer(bytes))) {
            if (reader.readDword() != MAGIC) throw new IllegalArgumentException("Unsupported native model transfer");
            reader.readDword(); // The descriptor carries the runtime format; source identity is separate.
            byte[] cache = reader.readByteArray();
            JsonObject descriptor = JsonParser.parseString(reader.readString()).getAsJsonObject();
            for (String timing : List.of("nativeParseNanos", "cacheSerializeNanos", "cacheCompressNanos", "cacheContentHashNanos")) {
                if (descriptor.has(timing)) ModelLoadProfiler.detail(timing + "=" + descriptor.get(timing).getAsLong());
            }
            if (descriptor.has("footerWarning")) {
                com.elfmcys.yesstevemodel.YesSteveModel.LOGGER.warn("[YSM CPU] Using partial standalone model footer: {}",
                        descriptor.get("footerWarning").getAsString());
            }
            byte[][] assets = new byte[count(reader)][];
            for (int i = 0; i < assets.length; i++) assets[i] = reader.readByteArray();
            RawYsmModel.RawGeometry[] geometries = new RawYsmModel.RawGeometry[count(reader)];
            for (int i = 0; i < geometries.length; i++) {
                try (var table = tableView(reader)) { geometries[i] = geometry(table, 0, ""); }
            }
            RawYsmModel.RawAnimationFile[] animations = new RawYsmModel.RawAnimationFile[count(reader)];
            for (int i = 0; i < animations.length; i++) {
                try (var table = tableView(reader)) { animations[i] = NativeAnimationParser.decode(table); }
            }
            end(reader);
            var tables = new Tables(assets, geometries, animations);
            RawYsmModel runtime = tables.model(descriptor);
            RawYsmModel catalog = descriptor.has("catalog") ? tables.model(descriptor.getAsJsonObject("catalog")) : runtime;
            String identity = descriptor.has("sourceContentId") ? descriptor.get("sourceContentId").getAsString() : null;
            long estimatedBytes = Math.addExact(bytes.length * 3L, retainedSourceBytes);
            PreprocessedModel result;
            if (descriptor.has("cacheCompression")) {
                if (descriptor.get("cacheCompression").getAsInt() != 1) {
                    throw new IllegalArgumentException("Unsupported native cache compression");
                }
                int rawLength = descriptor.get("cacheRawLength").getAsInt();
                var compressed = new PreprocessedModel.CompressedCache(cache, rawLength,
                        descriptor.get("cacheContentId").getAsString());
                long lazyPeak = Math.multiplyExact((long) rawLength, 2);
                result = new PreprocessedModel(runtime, catalog,
                        () -> NativeModelBridge.decompressModelBody(cache, 1, rawLength, rawLength),
                        compressed, identity, Math.addExact(estimatedBytes, lazyPeak));
                ModelLoadProfiler.detail("nativeTransfer=" + bytes.length + " bytes, rawCache=" + rawLength
                        + " bytes, compressedCache=" + cache.length + " bytes");
            } else if (cache.length == 0 && cacheBodySource != null) {
                result = new PreprocessedModel(runtime, catalog, cacheBodySource, identity, estimatedBytes);
            } else {
                result = new PreprocessedModel(runtime, catalog, cache, identity, estimatedBytes);
            }
            LazyRawModel rawSource = new LazyRawModel(result);
            Map<Integer, Supplier<RawYsmModel.RawAnimationFile>> originalFiles = new HashMap<>();
            collectSources(originalFiles, descriptor.getAsJsonObject("mainEntity"),
                    () -> rawSource.get().mainEntity.animationFiles);
            for (String group : List.of("vehicles", "projectiles")) {
                var entities = descriptor.getAsJsonArray(group);
                for (int entity = 0; entity < entities.size(); entity++) {
                    int index = entity;
                    collectSources(originalFiles, entities.get(entity).getAsJsonObject(), () ->
                            (group.equals("vehicles") ? rawSource.get().vehicles : rawSource.get().projectiles)
                                    .get(index).animationFiles);
                }
            }
            deferRaw(runtime, descriptor, originalFiles);
            if (catalog != runtime) deferRaw(catalog, descriptor.getAsJsonObject("catalog"), originalFiles);
            int pending = 0;
            for (var animation : animations) if (animation.rawFramesPending) pending++;
            ModelLoadProfiler.detail("nativeTransfer=" + bytes.length + " bytes, runtimeAnimationFiles=" + pending
                    + ", rawFramesDecoded=" + rawFrameCount(animations));
            return result;
        }
    }

    private static final class LazyRawModel {
        private final PreprocessedModel prepared;
        private RawYsmModel model;
        LazyRawModel(PreprocessedModel prepared) { this.prepared = prepared; }
        synchronized RawYsmModel get() {
            if (model == null) {
                ModelPreprocessing preprocessing = ModelPreprocessing.CURRENT.get();
                ModelPreprocessing.CURRENT.remove();
                try (var payload = new YsmCrypt.CachePayload(prepared.cacheBody(), 32)) {
                    // This payload owns raw bytes, so CachedModelReader uses the pure Java
                    // binary reader and cannot recursively create another native transfer.
                    model = CachedModelReader.read(payload);
                } catch (Exception error) {
                    throw new IllegalStateException("Could not restore source animation keyframes", error);
                } finally {
                    if (preprocessing != null) ModelPreprocessing.CURRENT.set(preprocessing);
                }
            }
            return model;
        }
    }

    private static void collectSources(Map<Integer, Supplier<RawYsmModel.RawAnimationFile>> output,
                                       JsonObject entity, Supplier<Map<String, RawYsmModel.RawAnimationFile>> files) {
        for (var entry : entity.getAsJsonObject("animationFiles").entrySet()) {
            int index = entry.getValue().getAsJsonObject().get("nativeAnimation").getAsInt();
            String name = entry.getKey();
            output.putIfAbsent(index, () -> files.get().get(name));
        }
    }

    private static void deferRaw(RawYsmModel model, JsonObject descriptor,
                                 Map<Integer, Supplier<RawYsmModel.RawAnimationFile>> files) {
        deferFiles(model.mainEntity.animationFiles, descriptor.getAsJsonObject("mainEntity"), files);
        for (String group : List.of("vehicles", "projectiles")) {
            var entities = group.equals("vehicles") ? model.vehicles : model.projectiles;
            for (int i = 0; i < entities.size(); i++) {
                deferFiles(entities.get(i).animationFiles, descriptor.getAsJsonArray(group).get(i).getAsJsonObject(), files);
            }
        }
    }

    private static void deferFiles(Map<String, RawYsmModel.RawAnimationFile> output, JsonObject entity,
                                   Map<Integer, Supplier<RawYsmModel.RawAnimationFile>> files) {
        for (var entry : entity.getAsJsonObject("animationFiles").entrySet()) {
            var file = output.get(entry.getKey());
            if (file.rawFramesPending) {
                int index = entry.getValue().getAsJsonObject().get("nativeAnimation").getAsInt();
                var source = files.get(index);
                if (source == null) throw new IllegalArgumentException("Runtime animation has no cache entry");
                file.deferRaw(source);
            }
        }
    }

    private static long rawFrameCount(RawYsmModel.RawAnimationFile[] files) {
        long frames = 0;
        for (var file : files) for (var animation : file.animations.values()) for (var bone : animation.boneAnimations) {
            frames += bone.rotation.size() + bone.position.size() + bone.scale.size();
        }
        return frames;
    }

    static RawYsmModel.RawGeometry geometry(byte[] bytes, int type, String hash) {
        try (YSMByteBuf reader = new YSMByteBuf(Unpooled.wrappedBuffer(bytes))) {
            return geometry(reader, type, hash);
        }
    }

    private static RawYsmModel.RawGeometry geometry(YSMByteBuf reader, int type, String hash) {
        var geometry = new RawYsmModel.RawGeometry();
        boolean present = reader.readDword() != 0;
        if (present) { geometry.modelType = type; geometry.sha256 = hash; }
        geometry.identifier = reader.readString();
        geometry.textureHeight = reader.readFloat(); geometry.textureWidth = reader.readFloat();
        geometry.visibleBoundsHeight = reader.readFloat(); geometry.visibleBoundsWidth = reader.readFloat();
        geometry.unkFloat1 = reader.readFloat(); geometry.unkFloat2 = reader.readFloat();
        int bounds = reader.readVarInt();
        if (bounds >= 0) {
            if (bounds > reader.getRawBuf().readableBytes() / Float.BYTES) throw new IllegalArgumentException("Invalid bounds count");
            geometry.visibleBoundsOffset = new float[bounds];
            for (int i = 0; i < bounds; i++) geometry.visibleBoundsOffset[i] = reader.readFloat();
        }
        geometry.footerPad1 = reader.readVarInt(); geometry.footerPad2 = reader.readVarInt(); geometry.footerPad3 = reader.readVarInt();
        int bones = count(reader);
        geometry.boneCubeCounts = new int[bones];
        var cubeFaces = new it.unimi.dsi.fastutil.ints.IntArrayList();
        for (int i = 0; i < bones; i++) {
            var bone = new RawYsmModel.RawBone(); bone.name = reader.readString(); bone.parentName = reader.readString();
            for (int k = 0; k < 3; k++) bone.pivot[k] = reader.readFloat();
            for (int k = 0; k < 3; k++) bone.rotation[k] = reader.readFloat();
            bone.unkPad1 = reader.readVarInt(); bone.unkPad2 = reader.readVarInt(); bone.unkPad3 = reader.readVarInt();
            bone.unkPad4 = reader.readVarInt(); bone.unkPad5 = reader.readVarInt();
            int cubes = count(reader);
            geometry.boneCubeCounts[i] = cubes;
            for (int j = 0; j < cubes; j++) {
                var cube = new RawYsmModel.RawCube();
                cube.unkInt1 = reader.readVarInt(); cube.unkInt2 = reader.readVarInt(); cube.unkInt3 = reader.readVarInt();
                int faces = count(reader);
                cubeFaces.add(faces);
                int floats = Math.multiplyExact(faces, 23);
                if (floats > reader.getRawBuf().readableBytes() / Float.BYTES) throw new IllegalArgumentException("Invalid face count");
                cube.packedFaces = new float[floats];
                for (int k = 0; k < floats; k++) cube.packedFaces[k] = reader.readFloat();
                bone.cubes.add(cube);
            }
            geometry.bones.add(bone);
        }
        geometry.cubeFaceCounts = cubeFaces.toIntArray();
        geometry.legacyMetadata = reader.readString();
        geometry.parentIndices = new int[bones];
        geometry.partMasks = new int[bones];
        geometry.calculationOrder = new int[bones];
        for (int i = 0; i < bones; i++) {
            geometry.parentIndices[i] = (int) reader.readDword();
            geometry.partMasks[i] = (int) reader.readDword();
        }
        for (int i = 0; i < bones; i++) geometry.calculationOrder[i] = (int) reader.readDword();
        end(reader);
        return geometry;
    }

    /** A retained slice bounds each decoder and releases on both success and failure. */
    private static YSMByteBuf tableView(YSMByteBuf reader) {
        int length = reader.readVarInt();
        if (length < 0 || length > reader.getRawBuf().readableBytes()) {
            throw new IllegalArgumentException("Invalid native table length");
        }
        return new YSMByteBuf(reader.getRawBuf().readRetainedSlice(length));
    }

    private static int count(YSMByteBuf reader) {
        int count = reader.readVarInt();
        if (count < 0 || count > reader.getRawBuf().readableBytes()) throw new IllegalArgumentException("Invalid native table count");
        return count;
    }

    private static void end(YSMByteBuf reader) {
        if (reader.getRawBuf().isReadable()) throw new IllegalArgumentException("Trailing native transfer data");
    }

    private record Tables(byte[][] assets, RawYsmModel.RawGeometry[] geometries,
                          RawYsmModel.RawAnimationFile[] animations) {
        RawYsmModel model(JsonObject descriptor) {
            RawYsmModel raw = GSON.fromJson(descriptor, RawYsmModel.class);
            JsonObject main = descriptor.getAsJsonObject("mainEntity");
            raw.mainEntity.mainModel = geometry(main.get("mainModel"));
            raw.mainEntity.armModel = geometry(main.get("armModel"));
            textures(raw.mainEntity.textures, main.getAsJsonObject("textures"));
            animations(raw.mainEntity.animationFiles, main.getAsJsonObject("animationFiles"));
            entities(raw.vehicles, descriptor.get("vehicles"));
            entities(raw.projectiles, descriptor.get("projectiles"));
            JsonObject metadata = descriptor.getAsJsonObject("metadata");
            for (int i = 0; i < raw.metadata.authors.size(); i++) {
                image(raw.metadata.authors.get(i).avatarImage, metadata.getAsJsonArray("authors").get(i).getAsJsonObject().get("avatarImage"));
            }
            images(raw.metadata.extraAvatars, metadata.get("extraAvatars"));
            images(raw.properties.backgroundImages, descriptor.getAsJsonObject("properties").get("backgroundImages"));
            dataFiles(raw.soundFiles, descriptor.getAsJsonObject("soundFiles"));
            JsonObject functions = descriptor.getAsJsonObject("functionFiles");
            raw.functionFiles.replaceAll((name, file) ->
                    new RawYsmModel.RawTextFile(file.hash, asset(functions.getAsJsonObject(name))));
            return raw;
        }

        private RawYsmModel.RawGeometry geometry(JsonElement element) {
            if (element == null || element.isJsonNull()) return null;
            JsonObject ref = element.getAsJsonObject();
            var source = geometries[index(ref, "nativeGeometry", geometries.length)];
            // Catalog and runtime may assign different types to the same immutable geometry table.
            var view = new RawYsmModel.RawGeometry();
            view.modelType = ref.get("modelType").getAsInt(); view.sha256 = ref.get("sha256").getAsString();
            view.identifier = source.identifier; view.textureWidth = source.textureWidth; view.textureHeight = source.textureHeight;
            view.visibleBoundsWidth = source.visibleBoundsWidth; view.visibleBoundsHeight = source.visibleBoundsHeight;
            view.visibleBoundsOffset = source.visibleBoundsOffset; view.unkFloat1 = source.unkFloat1; view.unkFloat2 = source.unkFloat2;
            view.footerPad1 = source.footerPad1; view.footerPad2 = source.footerPad2; view.footerPad3 = source.footerPad3;
            view.legacyMetadata = source.legacyMetadata; view.bones = source.bones;
            view.parentIndices = source.parentIndices; view.partMasks = source.partMasks; view.calculationOrder = source.calculationOrder;
            view.boneCubeCounts = source.boneCubeCounts; view.cubeFaceCounts = source.cubeFaceCounts;
            return view;
        }

        private void animations(Map<String, RawYsmModel.RawAnimationFile> output, JsonObject references) {
            for (var entry : references.entrySet()) {
                JsonObject ref = entry.getValue().getAsJsonObject();
                var source = animations[index(ref, "nativeAnimation", animations.length)];
                var view = new RawYsmModel.RawAnimationFile();
                view.animType = ref.get("animType").getAsInt(); view.fileHash = ref.get("fileHash").getAsString();
                view.animations = source.animations; view.preprocessed = source.preprocessed;
                view.rawFramesPending = source.rawFramesPending;
                output.put(entry.getKey(), view);
            }
        }

        private void entities(List<RawYsmModel.RawSubEntity> output, JsonElement references) {
            for (int i = 0; i < output.size(); i++) {
                var entity = output.get(i); JsonObject ref = references.getAsJsonArray().get(i).getAsJsonObject();
                entity.model = geometry(ref.get("model"));
                textures(entity.textures, ref.getAsJsonObject("textures"));
                animations(entity.animationFiles, ref.getAsJsonObject("animationFiles"));
            }
        }

        private void textures(Map<String, RawYsmModel.RawTexture> output, JsonObject references) {
            output.forEach((name, texture) -> {
                JsonObject ref = references.getAsJsonObject(name);
                texture.data = asset(ref);
                for (int i = 0; i < texture.subTextures.size(); i++) {
                    texture.subTextures.get(i).data = asset(ref.getAsJsonArray("subTextures").get(i).getAsJsonObject());
                }
            });
        }

        private void images(List<RawYsmModel.RawImage> output, JsonElement references) {
            for (int i = 0; i < output.size(); i++) image(output.get(i), references.getAsJsonArray().get(i));
        }

        private void image(RawYsmModel.RawImage output, JsonElement reference) {
            if (output != null) output.data = asset(reference.getAsJsonObject());
        }

        private void dataFiles(Map<String, RawYsmModel.RawDataFile> output, JsonObject references) {
            output.forEach((name, file) -> file.data = asset(references.getAsJsonObject(name)));
        }

        private byte[] asset(JsonObject reference) { return assets[index(reference, "nativeAsset", assets.length)]; }

        private static int index(JsonObject ref, String key, int size) {
            int index = ref.get(key).getAsInt();
            if (index < 0 || index >= size) throw new IllegalArgumentException("Invalid native table reference: " + key);
            return index;
        }
    }
}
