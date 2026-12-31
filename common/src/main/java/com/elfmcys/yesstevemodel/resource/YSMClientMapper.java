package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.audio.AudioTrackData;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.model.cache.ModelBakeCache;
import com.elfmcys.yesstevemodel.client.ClientModelInfo;
import com.elfmcys.yesstevemodel.client.model.MainModelData;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.texture.ShadersTextureType;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.Vector3v;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.file.*;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.resource.models.*;
import com.elfmcys.yesstevemodel.geckolib3.geo.BakedGeometry;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;

import java.util.*;
import java.util.stream.IntStream;

public class YSMClientMapper {
    private static final ThreadLocal<BuildTextures> BUILD_TEXTURES = new ThreadLocal<>();

    private static final class GeometryBuild {
        final String key;
        final RawYsmModel.RawGeometry raw;
        final int textureCount;
        final ModelBakeCache.Geometry data;
        final boolean cached;
        boolean hasImage, failed;

        GeometryBuild(String key, RawYsmModel.RawGeometry raw, int skins, ModelBakeCache.Session cache) {
            this.key = key;
            this.raw = raw;
            textureCount = Math.max(1, skins);
            var previous = cache.get(key, raw, textureCount);
            cached = previous != null;
            data = cached || raw == null ? previous : new ModelBakeCache.Geometry(raw, textureCount, skins > 0);
        }

        void accept(TranslucencyScanner.AlphaIndex index, int skin) {
            if (index == null) {
                failed = true;
                return;
            }
            hasImage = true;
            TranslucencyScanner.accumulate(index, raw, data, skin);
        }
    }

    private record SkinUse(GeometryBuild geometry, int skin) {}
    private record SubEntityBuild(RawYsmModel.RawSubEntity raw, GeometryBuild geometry, OuterFileTexture texture) {}

    private static final class BuildTextures {
        final List<OuterFileTexture> owned = new ArrayList<>();
        final Map<RawYsmModel.RawTexture, OuterFileTexture> textures = new IdentityHashMap<>();
        final Map<OuterFileTexture, List<SkinUse>> uses = new IdentityHashMap<>();
        final Set<OuterFileTexture> retainPixels = Collections.newSetFromMap(new IdentityHashMap<>());
        final List<OuterFileTexture> pending = new ArrayList<>();
        long textureDecodeNanos, textureAcquireNanos, textureAlphaNanos, textureIndexNanos;
        int analyzedTextures;

        GeometryBuild geometry(String key, RawYsmModel.RawGeometry raw, Collection<OuterFileTexture> skins,
                               OuterFileTexture preferred, ModelBakeCache.Session cache) {
            var build = new GeometryBuild(key, raw, skins.size(), cache);
            if (preferred != null) retainPixels.add(preferred);
            if (build.cached || raw == null) return build;
            int skin = 0;
            for (var texture : skins) {
                var targets = uses.computeIfAbsent(texture, source -> {
                    pending.add(source);
                    return new ArrayList<>();
                });
                targets.add(new SkinUse(build, skin++));
            }
            return build;
        }

        List<SubEntityBuild> subEntities(String prefix, List<RawYsmModel.RawSubEntity> entities, ModelBakeCache.Session cache) {
            var builds = new ArrayList<SubEntityBuild>(entities.size());
            for (var sub : entities) {
                ModelLoadCheckpoint.check();
                List<OuterFileTexture> skins = new ArrayList<>(sub.textures.size());
                for (var texture : sub.textures.values()) skins.add(toTextureWithPbr(texture));
                OuterFileTexture primary = skins.isEmpty() ? null : skins.getFirst();
                var geometry = geometry(prefix + builds.size(), sub.model, skins, primary, cache);
                builds.add(new SubEntityBuild(sub, geometry, primary));
            }
            return builds;
        }

        void analyze(OuterFileTexture preferred) {
            // Decode priority is independent of the original skin indices recorded above.
            if (preferred != null && pending.remove(preferred)) pending.addFirst(preferred);
            for (int i = 0; i < pending.size(); i++) {
                ModelLoadCheckpoint.check();
                if (Thread.currentThread().isInterrupted()) {
                    throw new java.util.concurrent.CancellationException("Model texture analysis interrupted");
                }
                for (int next = i; next < Math.min(i + 3, pending.size()); next++) pending.get(next).prepareAsync();
                analyzeSkin(pending.get(i));
            }
            pending.clear();
            retainPixels.clear();
        }

        private void analyzeSkin(OuterFileTexture texture) {
            TranslucencyScanner.AlphaIndex index = null;
            try {
                var alpha = texture.analyzeAlphaClassified(retainPixels.contains(texture));
                long indexing = System.nanoTime();
                index = new TranslucencyScanner.AlphaIndex(alpha);
                analyzedTextures++;
                textureDecodeNanos += alpha.decodeNanos();
                textureAcquireNanos += alpha.acquireNanos();
                textureAlphaNanos += alpha.extractionNanos();
                textureIndexNanos += System.nanoTime() - indexing;
            } catch (java.util.concurrent.CancellationException cancelled) {
                throw cancelled;
            } catch (Exception error) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new java.util.concurrent.CancellationException("Model texture analysis interrupted");
                }
                YesSteveModel.LOGGER.warn("[YSM Load] Texture alpha analysis failed", error);
            }
            // A single index serves the main mesh, arms and every related submodel, then expires here.
            for (SkinUse target : uses.remove(texture)) target.geometry.accept(index, target.skin);
        }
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
        if (building != null) building.textures.put(raw, texture);
        return texture;
    }

    public static ClientModelInfo buildParsedBundle(RawYsmModel raw, String modelId) {
        return buildParsedBundle(raw, modelId, null);
    }

    public static ClientModelInfo buildParsedBundle(RawYsmModel raw, String modelId, String revision) {
        return buildParsedBundle(raw, modelId, revision, null);
    }

    public static ClientModelInfo buildParsedBundle(RawYsmModel raw, String modelId, String revision, String preferredTexture) {
        return buildParsedBundle(raw, modelId, revision, preferredTexture, null);
    }

    public static ClientModelInfo buildParsedBundle(RawYsmModel raw, String modelId, String revision,
                                                    String preferredTexture, ModelExpressionParser.DeferredExpressions deferred) {
        Vector3v.beginConstantPooling();
        BuildTextures previousTextures = BUILD_TEXTURES.get();
        BuildTextures textures = new BuildTextures();
        BUILD_TEXTURES.set(textures);
        boolean completed = false;
        long started = System.nanoTime();
        try (var expressions = ModelExpressionParser.begin(deferred);
             var cache = ModelBakeCache.open(revision == null ? null : LocalModelRepository.CACHE_INTERNAL, revision)) {
            Map<String, OuterFileTexture> mainTextures = new LinkedHashMap<>();
            for (var rt : raw.mainEntity.textures.values()) mainTextures.put(rt.name, toTextureWithPbr(rt));
            OuterFileTexture selected = mainTextures.get(preferredTexture);
            if (selected == null) selected = mainTextures.get(raw.properties.defaultTexture);
            if (selected == null && !mainTextures.isEmpty()) selected = mainTextures.values().iterator().next();
            if (selected != null) selected.prepareAsync();
            var main = textures.geometry("main", raw.mainEntity.mainModel, mainTextures.values(), selected, cache);
            var arm = raw.mainEntity.armModel == null ? null
                    : textures.geometry("arm", raw.mainEntity.armModel, mainTextures.values(), selected, cache);
            var projectileBuilds = textures.subEntities("projectile/", raw.projectiles, cache);
            var vehicleBuilds = textures.subEntities("vehicle/", raw.vehicles, cache);
            textures.analyze(selected);
            ModelLoadCheckpoint.check();
            long texturesReady = System.nanoTime();

            GeometryDescription context = buildContext(raw.mainEntity.mainModel);
            GeoModel mainMesh = buildPreparedMesh(main, context, raw.properties.allCutout, cache);
            GeoModel armMesh = arm == null ? mainMesh : buildPreparedMesh(arm, context, raw.properties.allCutout, cache);
            ModelLoadCheckpoint.check();
            long geometryReady = System.nanoTime();

            Map<String, AnimationFile> animations = new LinkedHashMap<>();
            for (var entry : raw.mainEntity.animationFiles.entrySet()) {
                animations.put(entry.getKey(), new AnimationFile(ModelAnimationConverter.buildAnimations(entry.getValue(), raw.properties.mergeMultilineExpr)));
            }
            List<AnimationControllerFile> controllers = new ArrayList<>();
            for (var file : raw.mainEntity.animationControllerFiles) {
                var controllerMap = ModelAnimationConverter.buildControllers(file.controllers, raw.properties.mergeMultilineExpr);
                if (!controllerMap.isEmpty()) controllers.add(new AnimationControllerFile(controllerMap));
            }
            ModelLoadCheckpoint.check();
            long animationsReady = System.nanoTime();
            MainModelData mainModelData = new MainModelData(new GeoModel[]{mainMesh, armMesh}, animations,
                    controllers.toArray(new AnimationControllerFile[0]), buildTextureMap(mainTextures));
            ModelExtraResourcesFile extraResources = buildExtraResources(raw);
            ModelLoadCheckpoint.check();
            long resourcesReady = System.nanoTime();
            long submodelsStarted = System.nanoTime();
            ProjectileModelFiles[] projectiles = buildExtraItemModels(projectileBuilds, context, raw.properties.mergeMultilineExpr, cache);
            long projectilesReady = System.nanoTime();
            VehicleModelFiles[] vehicles = buildExtraEntityModels(vehicleBuilds, context, raw.properties.mergeMultilineExpr, cache);
            long vehiclesReady = System.nanoTime();

            Map<String, OuterFileTexture> avatars = new LinkedHashMap<>();
            for (var author : raw.metadata.authors) {
                var avatar = author.avatarImage;
                if (avatar != null) avatars.put(avatar.name, toTexture(avatar.data, avatar.format, avatar.width, avatar.height));
            }
            ClientModelInfo result = new ClientModelInfo(mainModelData, projectiles, vehicles, extraResources,
                    buildModelInfo(raw), avatars, buildExtraTextures(raw));
            long metadataReady = System.nanoTime();
            YesSteveModel.LOGGER.info("[YSM Load] {} build stages: textures/alpha={}ms, geometry={}ms, animations={}ms, resources={}ms, submodels/metadata={}ms, bakedHits={}",
                    modelId, (texturesReady - started) / 1_000_000, (geometryReady - texturesReady) / 1_000_000,
                    (animationsReady - geometryReady) / 1_000_000, (resourcesReady - animationsReady) / 1_000_000,
                    (metadataReady - resourcesReady) / 1_000_000, cache.hits());
            YesSteveModel.LOGGER.info("[YSM Load] {} submodel stages: projectiles={}ms ({}), vehicles={}ms ({}), metadata={}ms",
                    modelId, (projectilesReady - submodelsStarted) / 1_000_000, projectiles.length,
                    (vehiclesReady - projectilesReady) / 1_000_000, vehicles.length,
                    (metadataReady - vehiclesReady) / 1_000_000);
            // Decode elapsed sums include worker time; acquire latency may overlap that work.
            YesSteveModel.LOGGER.info("[YSM Load] {} texture analysis: count={}, decodeElapsedSum={}ms, pixelAcquire={}ms, alphaClassify={}ms, index={}ms",
                    modelId, textures.analyzedTextures, textures.textureDecodeNanos / 1_000_000,
                    textures.textureAcquireNanos / 1_000_000, textures.textureAlphaNanos / 1_000_000,
                    textures.textureIndexNanos / 1_000_000);
            completed = true;
            return result;
        } finally {
            if (!completed) textures.owned.forEach(OuterFileTexture::discardPreparedImage);
            if (previousTextures == null) BUILD_TEXTURES.remove();
            else BUILD_TEXTURES.set(previousTextures);
            Vector3v.endConstantPooling();
        }
    }

    private static GeoModel buildPreparedMesh(GeometryBuild build, GeometryDescription context,
                                              boolean allCutout, ModelBakeCache.Session cache) {
        ModelLoadCheckpoint.check();
        var rawGeo = build.raw;
        int textureCount = build.textureCount;
        if (rawGeo == null || rawGeo.bones.isEmpty()) {
            return buildMesh(new GeoBone[0], Map.of(), context, new boolean[textureCount]);
        }
        var data = build.data;
        // If every image failed, keep the raw faces. A partial scan still supplies the geometry flags
        // from valid images, but cannot certify per-skin passes or populate the derived cache.
        if (!build.cached && !build.hasImage) Arrays.fill(data.faces, (byte) TranslucencyScanner.FLAG_VISIBLE);
        boolean classified = !build.failed && data.alphaPasses.length != 0;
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
            var geometry = new BakedGeometry.Builder();
            for (var rc : rb.cubes) {
                int firstFace = geometry.faceCount();
                boolean cubeHasHole = false;
                for (var rf : rc.faces) {
                    int passOffset = classified ? faceIndex * textureCount : -1;
                    int state = data.faces[faceIndex++];
                    if ((state & TranslucencyScanner.FLAG_VISIBLE) == 0) continue;
                    if (!build.cached) {
                        cubeHasHole |= (state & TranslucencyScanner.FLAG_HAS_HOLE) != 0;
                        if (!forceCull && isNegativeSizedFace(rf)) forceCull = true;
                    }
                    geometry.addFace(rf.positions, rf.normal, rf.uvs,
                            (state & TranslucencyScanner.FLAG_TRANSLUCENT) != 0, passOffset);
                }
                int visibleFaces = geometry.faceCount() - firstFace;
                boolean cullable = false;
                if (build.cached) {
                    cullable = data.culled[cubeIndex] != 0;
                } else if (visibleFaces > 0) {
                    // Test only facts that can still change the routing, preserving the original shell.
                    cullable = forceCull || (!cubeHasHole && visibleFaces >= 5)
                            || CubeFaceCulling.hasInvertedFaces(rc)
                            || (!cubeHasHole && visibleFaces > 1 && geometry.isZeroThickness(firstFace));
                }
                if (cullable) geometry.markCullable(firstFace);
                if (!build.cached) data.culled[cubeIndex] = (byte) (cullable ? 1 : 0);
                cubeIndex++;
            }
            bb.geometry = geometry.build();
            bakedBones.add(bb);
        }
        int[] parents = data.parents;
        for (int i = 0; i < bakedBones.size(); i++) {
            var bone = bakedBones.get(i);
            if (!build.cached) {
                String parent = parentMap.get(bone.name);
                parents[i] = parent == null || parent.isEmpty() ? -1 : boneIndices.getOrDefault(parent, -1);
            }
            bone.parentIdx = parents[i];
        }
        int[] calculationOrder = BoneHierarchy.calculationOrder(parents);
        for (int index : calculationOrder) {
            var bone = bakedBones.get(index);
            bone.partMask = switch (bone.name) {
                case "LeftArm" -> 1; case "RightArm" -> 2; case "Background" -> 3;
                default -> bone.parentIdx == -1 ? 0 : bakedBones.get(bone.parentIdx).partMask;
            };
            if (!build.cached) data.partMasks[index] = bone.partMask;
        }
        GeoModel mesh = buildMesh(geoBones, parentMap, context, data.translucent.clone());
        mesh.bakedBones = bakedBones;
        if (classified) mesh.setFaceAlphaPasses(data.alphaPasses, textureCount);
        if (!build.cached && !build.failed) cache.put(build.key, data);
        return mesh;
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
        for (Map.Entry<String, RawYsmModel.RawTextFile> entry : raw.functionFiles.entrySet()) {
            String name = entry.getKey();
            String molangScript = entry.getValue().text();
            try {
                functions.put(name, ModelExpressionParser.parse(molangScript, true));
            } catch (Exception e) {
            }
        }

        Map<String, Map<String, String>> translations = new LinkedHashMap<>();
        for (Map.Entry<String, RawYsmModel.RawLanguageFile> entry : raw.languageFiles.entrySet()) {
            translations.put(entry.getKey(), entry.getValue().data);
        }

        return new ModelExtraResourcesFile(sounds, functions, translations);
    }

    private static ProjectileModelFiles[] buildExtraItemModels(List<SubEntityBuild> builds, GeometryDescription context,
                                                                boolean mergeMultilineExpr, ModelBakeCache.Session cache) {
        ProjectileModelFiles[] result = new ProjectileModelFiles[builds.size()];
        for (int i = 0; i < result.length; i++) {
            SubEntityData data = buildSubEntity(builds.get(i), context, mergeMultilineExpr, cache);
            result[i] = new ProjectileModelFiles(data.matches, data.mesh, data.animations, data.controllers, data.texture);
        }
        return result;
    }

    private static VehicleModelFiles[] buildExtraEntityModels(List<SubEntityBuild> builds, GeometryDescription context,
                                                               boolean mergeMultilineExpr, ModelBakeCache.Session cache) {
        VehicleModelFiles[] result = new VehicleModelFiles[builds.size()];
        for (int i = 0; i < result.length; i++) {
            SubEntityData data = buildSubEntity(builds.get(i), context, mergeMultilineExpr, cache);
            result[i] = new VehicleModelFiles(data.matches, data.mesh, data.animations, data.controllers, data.texture);
        }
        return result;
    }

    private record SubEntityData(String[] matches, GeoModel mesh, AnimationFile animations,
                                 AnimationControllerFile controllers, OuterFileTexture texture) {}

    private static SubEntityData buildSubEntity(SubEntityBuild build, GeometryDescription context,
                                                boolean mergeMultilineExpr, ModelBakeCache.Session cache) {
        var sub = build.raw;
        GeoModel mesh = buildPreparedMesh(build.geometry, context, false, cache);
        ModelLoadCheckpoint.check();
        Map<String, Animation> animations = new LinkedHashMap<>();
        for (var file : sub.animationFiles.values()) animations.putAll(ModelAnimationConverter.buildAnimations(file, mergeMultilineExpr));
        Map<String, AnimationController> controllers = new LinkedHashMap<>();
        if (sub.animationControllerFiles != null) {
            for (var file : sub.animationControllerFiles) {
                if (file.controllers != null) controllers.putAll(ModelAnimationConverter.buildControllers(file.controllers, mergeMultilineExpr));
            }
        }
        String[] matches = sub.matchIds != null && sub.matchIds.length > 0 ? sub.matchIds : new String[]{"unknown"};
        return new SubEntityData(matches, mesh, new AnimationFile(animations), new AnimationControllerFile(controllers), build.texture);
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
        return ModelAnimationConverter.parse(array, mergeMultilineExpr);
    }

    public static IValue parse(String str) {
        return ModelAnimationConverter.parse(str);
    }

    private static String[] buildPath(String targetBone, Map<String, String> parentMap) {
        List<String> path = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        String current = targetBone;
        while (current != null && !current.isEmpty()) {
            if (!parentMap.containsKey(current)) return new String[0];
            if (!visited.add(current)) throw new IllegalArgumentException("Cyclic bone hierarchy: " + current);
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
        float[] points = f.positions;
        float ax = points[3] - points[0];
        float ay = points[4] - points[1];
        float az = points[5] - points[2];

        float bx = points[6] - points[0];
        float by = points[7] - points[1];
        float bz = points[8] - points[2];

        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;

        float len2 = nx * nx + ny * ny + nz * nz;
        if (len2 <= 1e-10f) {
            bx = points[9] - points[0];
            by = points[10] - points[1];
            bz = points[11] - points[2];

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
