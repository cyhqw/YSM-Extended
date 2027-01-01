package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.audio.AudioTrackData;
import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel.*;

/** Reads the standalone V3 plaintext. Its historical layouts differ from the cache wire format. */
public final class YSMV3Deserializer {
    private static final int MAX_STRING_BYTES = 16 * 1024 * 1024;
    private static final int MAX_IMAGE_BYTES = 66 * 1024 * 1024;
    private static final int MAX_SOUND_BYTES = 4 * 1024 * 1024;
    private static final String ARROW_TEXTURE = "/ARROW\\";

    private final ByteBuffer input;
    private final int format;
    private final RawYsmModel model = new RawYsmModel();
    private final AnimationValuePool animationValues = new AnimationValuePool();
    private static final HexFormat HEX = HexFormat.of();
    private RawMetadata legacyMetadata;
    private List<String> legacyExtraAnimations;
    private boolean legacyFree;

    private YSMV3Deserializer(byte[] plaintext) throws IOException {
        input = ByteBuffer.wrap(plaintext).order(ByteOrder.LITTLE_ENDIAN);
        requireBytes(Integer.BYTES);
        format = input.getInt();
        if (format < 1 || format > 32) throw malformed("unsupported internal format " + format);
        model.formatVersion = format;
        model.footer.version = format;
        model.footer.unkInt1 = 0;
    }

    public static RawYsmModel deserialize(byte[] plaintext) throws IOException {
        return new YSMV3Deserializer(plaintext).readModel();
    }

    public static RawYsmModel deserialize(byte[] plaintext, boolean legacyLocalWriter) throws Exception {
        if (!legacyLocalWriter || plaintext.length < Integer.BYTES) return deserialize(plaintext);
        int format = ByteBuffer.wrap(plaintext).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if (format < 26 || format > 32) return deserialize(plaintext);

        // Earlier local exports embedded the cache body before writing the standalone footer.
        try (var reader = new YSMBinaryDeserializer(plaintext)) {
            RawYsmModel model = reader.deserializeKeepOpen();
            var buffer = reader.getReader();
            model.footer.version = format >= 27 ? buffer.readVarInt() : format;
            if (buffer.readVarInt() != 1) throw new IOException("Invalid local YSM V3 export footer");
            model.footer.rand = buffer.readString();
            model.footer.time = buffer.readVarLong();
            model.footer.extra = buffer.readString();
            model.footer.unkInt2 = buffer.readVarInt();
            if (buffer.getRawBuf().isReadable()) throw new IOException("Trailing bytes in local YSM V3 export");
            return model;
        }
    }

    private RawYsmModel readModel() throws IOException {
        if (format < 19) readHistoricalModel();
        else readCurrentModel();
        if (input.hasRemaining()) throw malformed("trailing plaintext");

        String hash = model.properties.sha256;
        if (hash.length() != 32) throw malformed("invalid model hash");
        try {
            HEX.parseHex(hash);
            model.properties.sha256 = hash.toLowerCase(java.util.Locale.ROOT);
        } catch (IllegalArgumentException ex) {
            throw malformed("invalid model hash");
        }
        if (model.properties.extraAnimations.isEmpty()) {
            for (int i = 0; i < 8; i++) model.properties.extraAnimations.put("extra" + i, "");
        }
        // The private runtime and cache require geometry and a texture for each replacement target.
        model.projectiles.removeIf(sub -> sub.model == null || sub.textures.isEmpty());
        return model;
    }

    private void readCurrentModel() throws IOException {
        readSounds(true);
        model.functionFiles = readMap(this::text, () -> new RawTextFile(sourceHash(), text()));
        model.languageFiles = readMap(this::text, () -> new RawLanguageFile(sourceHash(), stringMap()));

        if (format >= 27) {
            readReplacements(model.vehicles);
            readReplacements(model.projectiles);
        } else {
            readReplacementMap(model.projectiles);
            if (format >= 21) readReplacementMap(model.vehicles);
        }

        if (flag()) {
            var animations = readMap(() -> ranged(1, 13, "player animation type"), () -> readAnimationFile(sourceHash()));
            if (animations.containsKey(5)) throw malformed("arrow animation in player model");
            animations.forEach(this::addPlayerAnimation);
            readMap(this::text, () -> readControllerFile(sourceHash())).forEach((name, file) -> {
                file.name = name;
                model.mainEntity.animationControllerFiles.add(file);
            });
            model.mainEntity.textures = readMap(this::text, () -> readTexture(true));
            model.mainEntity.textures.forEach((name, texture) -> texture.name = name);
            readMap(() -> ranged(1, 2, "player model type"), this::readGeometryWithHash).forEach(this::addPlayerGeometry);
        }

        model.properties.sha256 = sourceHash();
        if (flag()) readMetadata();
        readProperties();
        bindAvatars(readImages());
        if (format >= 20) model.properties.backgroundImages.addAll(readImages().values());
        if (format >= 27) model.footer.version = number();
        if (flag()) readExportInfo();
        text(); // order_info
    }

    private void readReplacements(List<RawSubEntity> target) throws IOException {
        for (int i = 0, count = count(); i < count; i++) {
            RawSubEntity sub = readReplacement(i);
            sub.matchIds = strings().toArray(String[]::new);
            target.add(sub);
        }
    }

    private void readReplacementMap(List<RawSubEntity> target) throws IOException {
        var sorted = new TreeMap<String, RawSubEntity>(YSMV3Deserializer::compareCodePoints);
        for (int i = 0, count = count(); i < count; i++) {
            String key = text();
            RawSubEntity sub = readReplacement(i);
            sub.matchIds = new String[]{key};
            putUnique(sorted, key, sub);
        }
        target.addAll(sorted.values());
    }

    private RawSubEntity readReplacement(int index) throws IOException {
        var sub = new RawSubEntity();
        if (flag()) sub.animationFiles.put("sub_anim", readAnimationFile(sourceHash()));
        if (format >= 22 && flag()) sub.animationControllerFiles.add(readControllerFile(sourceHash()));
        RawTexture texture = readTexture(true);
        texture.name = "base_texture_" + index;
        sub.textures.put(texture.name, texture);
        sub.model = readGeometryWithHash();
        return sub;
    }

    private void readHistoricalModel() throws IOException {
        for (int i = 0, count = count(); i < count; i++) ranged(1, 3, "feature");
        Map<Integer, RawGeometry> geometries = new LinkedHashMap<>();
        for (int i = 0, count = count(); i < count; i++) {
            int type = ranged(1, 3, "model type");
            putUnique(geometries, type, flag() ? readGeometry(type == 1) : null);
        }
        Map<Integer, RawAnimationFile> animations = readMap(() -> ranged(1, 11, "animation type"),
                () -> flag() ? readAnimationFile("") : null);
        if (format >= 10) {
            var controllers = new ArrayList<RawAnimationControllerFile>();
            for (int i = 0, count = count(); i < count; i++) controllers.add(flag() ? readControllerFile("") : null);
            Map<String, String> hashes = readMap(this::text, this::sourceHash);
            if (controllers.size() != hashes.size()) throw malformed("controller names do not match entries");
            int index = 0;
            for (var entry : hashes.entrySet()) {
                RawAnimationControllerFile file = controllers.get(index++);
                if (file != null) {
                    file.name = entry.getKey();
                    file.hash = entry.getValue();
                    model.mainEntity.animationControllerFiles.add(file);
                }
            }
        }

        Map<String, RawTexture> textures = readMap(this::text, () -> {
            if (format < 3 && !flag()) throw malformed("missing historical texture");
            return readTexture(false);
        });
        if (format >= 11) {
            readSounds(false);
            var hashes = readMap(this::text, this::sourceHash);
            model.soundFiles.forEach((key, sound) -> sound.hash = hashes.getOrDefault(key, ""));
        }
        if (format >= 16) {
            var functions = stringMap();
            var hashes = readMap(this::text, this::sourceHash);
            functions.forEach((key, source) -> model.functionFiles.put(key, new RawTextFile(hashes.getOrDefault(key, ""), source)));
        }
        if (format >= 18) {
            var languages = readMap(this::text, this::stringMap);
            var hashes = readMap(this::text, this::sourceHash);
            languages.forEach((key, entries) -> model.languageFiles.put(key, new RawLanguageFile(hashes.getOrDefault(key, ""), entries)));
        }
        Map<String, RawImage> avatars = format >= 4 ? readImages() : Map.of();
        Map<Integer, String> geometryHashes = readMap(() -> ranged(1, 3, "model hash type"), this::sourceHash);
        Map<Integer, String> animationHashes = readMap(() -> ranged(1, 11, "animation hash type"), this::sourceHash);
        Map<String, TextureHashes> textureHashes = readMap(this::text, () -> new TextureHashes(sourceHash(),
                format >= 3 ? readMap(this::number, this::sourceHash) : Map.of()));
        model.properties.sha256 = sourceHash();

        var arrow = new RawSubEntity();
        arrow.matchIds = new String[]{"minecraft:arrow"};
        for (var entry : geometries.entrySet()) {
            RawGeometry geo = entry.getValue();
            if (geo == null) continue;
            int type = entry.getKey();
            geo.sha256 = geometryHashes.getOrDefault(type, "");
            if (type == 3) arrow.model = geo;
            else addPlayerGeometry(type, geo);
        }
        for (var entry : animations.entrySet()) {
            RawAnimationFile file = entry.getValue();
            if (file == null) continue;
            int type = entry.getKey();
            file.fileHash = animationHashes.getOrDefault(type, "");
            if (type == 5) arrow.animationFiles.put("sub_anim", file);
            else addPlayerAnimation(type, file);
        }
        Map<String, TextureHashes> migratedHashes = new LinkedHashMap<>();
        if (format == 1) textureHashes.forEach((name, hashes) -> migratedHashes.putIfAbsent(legacyTextureName(name), hashes));
        for (var entry : textures.entrySet()) {
            RawTexture texture = entry.getValue();
            texture.name = legacyTextureName(entry.getKey());
            TextureHashes hashes = textureHashes.getOrDefault(texture.name, migratedHashes.get(texture.name));
            if (hashes != null) {
                texture.hash = hashes.base();
                for (var layer : texture.subTextures) layer.hash = hashes.layers().getOrDefault(layer.specularType, "");
            }
            putUnique(ARROW_TEXTURE.equals(texture.name) ? arrow.textures : model.mainEntity.textures, texture.name, texture);
        }
        if (arrow.model != null && !arrow.textures.isEmpty()) model.projectiles.add(arrow);

        if (format >= 2 && flag()) {
            if (flag()) readMetadata();
            readProperties();
        } else {
            RawGeometry main = model.mainEntity.mainModel;
            if (main != null) {
                model.properties.heightScale = main.unkFloat1;
                model.properties.widthScale = main.unkFloat2;
            }
            if (!model.mainEntity.textures.isEmpty()) model.properties.defaultTexture = model.mainEntity.textures.keySet().iterator().next();
            if (legacyMetadata != null) {
                model.metadata = legacyMetadata;
                model.properties.isFree = legacyFree;
                for (int i = 0; i < legacyExtraAnimations.size(); i++) {
                    model.properties.extraAnimations.put("extra" + i, legacyExtraAnimations.get(i));
                }
            }
        }
        bindAvatars(avatars);
        if (format >= 6 && flag()) readExportInfo();
    }

    private String legacyTextureName(String name) {
        if (format != 1) return name;
        if (name.equals("arrow.png")) return ARROW_TEXTURE;
        return name.endsWith(".png") ? name.substring(0, name.length() - 4) : name;
    }

    private void readSounds(boolean withHashes) throws IOException {
        for (int i = 0, count = count(); i < count; i++) {
            String name = text();
            String hash = withHashes ? sourceHash() : "";
            byte[] data = bytes(MAX_SOUND_BYTES);
            if (AudioTrackData.validateLegacySound(data)) putUnique(model.soundFiles, name, new RawDataFile(hash, data));
        }
    }

    private void addPlayerGeometry(int type, RawGeometry geo) {
        geo.modelType = type;
        if (type == 1) model.mainEntity.mainModel = geo;
        if (type == 2) model.mainEntity.armModel = geo;
    }

    private void addPlayerAnimation(int type, RawAnimationFile file) {
        file.animType = type;
        if (type >= 1 && type <= 13 && type != 5) {
            model.mainEntity.animationFiles.put(YSMFolderDeserializer.getAnimKeyFromType(type), file);
        }
    }

    private RawGeometry readGeometryWithHash() throws IOException {
        String hash = sourceHash();
        RawGeometry geo = readGeometry(false);
        geo.sha256 = hash;
        return geo;
    }

    private RawGeometry readGeometry(boolean useExtraInfo) throws IOException {
        var geo = new RawGeometry();
        for (int i = 0, count = count(65_536); i < count; i++) {
            if ((i & 255) == 0) ModelLoadCheckpoint.check();
            var bone = new RawBone();
            bone.parentName = text();
            for (int j = 0, cubes = count(); j < cubes; j++) {
                var cube = new RawCube();
                if (format == 5) cube.faces.add(readFace());
                else {
                    for (int k = 0, faces = count(6); k < faces; k++) cube.faces.add(readFace());
                    cube.unkInt1 = bool() ? 1 : 0;
                    cube.unkInt2 = bool() ? 1 : 0;
                    cube.unkInt3 = bool() ? 1 : 0;
                }
                bone.cubes.add(cube);
            }
            bone.name = text();
            bone.unkPad1 = bool() ? 1 : 0;
            bone.unkPad2 = bool() ? 1 : 0;
            bone.unkPad3 = bool() ? 1 : 0;
            bone.unkPad4 = bool() ? 1 : 0;
            bone.unkPad5 = bool() ? 1 : 0;
            readVector(bone.pivot);
            readVector(bone.rotation);
            geo.bones.add(bone);
        }
        geo.identifier = text();
        geo.textureHeight = floating();
        geo.textureWidth = floating();
        geo.visibleBoundsHeight = floating();
        geo.visibleBoundsWidth = floating();
        geo.visibleBoundsOffset = new float[count(input.remaining() / Float.BYTES)];
        readVector(geo.visibleBoundsOffset);
        geo.unkFloat1 = floating();
        geo.unkFloat2 = floating();
        if (flag()) readGeometryInfo(useExtraInfo);
        stringMap(); // variables
        strings(); // initialize
        strings(); // pre_animation
        if (format == 5) number(); // global cube count from before quad flattening
        return geo;
    }

    private void readGeometryInfo(boolean useExtraInfo) throws IOException {
        var metadata = new RawMetadata();
        metadata.name = text();
        metadata.tips = text();
        List<String> names = strings();
        for (String name : strings()) {
            var author = new RawMetadata.Author();
            author.name = name;
            metadata.authors.add(author);
        }
        metadata.licenseType = text();
        boolean free = bool();
        if (useExtraInfo) {
            legacyMetadata = metadata;
            legacyExtraAnimations = names;
            legacyFree = free;
        }
    }

    private RawFace readFace() throws IOException {
        var face = new RawFace();
        readVector(face.normal);
        for (int i = 0; i < 4; i++) {
            for (int axis = 0; axis < 3; axis++) face.positions[i * 3 + axis] = floating();
            face.uvs[i * 2] = floating();
            face.uvs[i * 2 + 1] = floating();
        }
        return face;
    }

    private RawAnimationFile readAnimationFile(String hash) throws IOException {
        var file = new RawAnimationFile();
        file.fileHash = hash;
        for (int i = 0, count = count(); i < count; i++) {
            var anim = new RawAnimation();
            anim.name = text();
            anim.length = floating() / 20.0f;
            anim.loopMode = number();
            if (format >= 10) {
                if (flag()) molang(); // start_delay
                if (flag()) molang(); // loop_delay
                if (flag()) anim.blendWeight = molang();
                if (flag()) bool(); // override_previous_animation
            }
            for (int j = 0, bones = count(); j < bones; j++) {
                var bone = new RawBoneAnimation();
                bone.boneName = animationValues.text(text());
                readChannel(bone.rotation);
                readChannel(bone.position);
                readChannel(bone.scale);
                anim.boneAnimations.add(bone);
            }
            for (int j = 0, frames = count(); j < frames; j++) {
                var event = new RawTimelineEvent();
                event.events = strings();
                event.timestamp = floating() / 20.0f;
                anim.timelineEvents.add(event);
            }
            if (format >= 11) {
                for (int j = 0, effects = count(); j < effects; j++) {
                    var effect = new RawSoundEffect();
                    effect.effectName = text();
                    effect.timestamp = floating() / 20.0f;
                    anim.soundEffects.add(effect);
                }
            }
            file.animations.putIfAbsent(anim.name, anim);
        }
        return file;
    }

    private void readChannel(List<RawKeyframe> channel) throws IOException {
        int count = count();
        if (channel instanceof ArrayList<?> list) list.ensureCapacity(Math.min(256, count));
        for (int i = 0; i < count; i++) {
            float timestamp = floating() / 20.0f;
            int easing = number();
            RawMolangVector first = readKeyframeVector();
            boolean hasPre = flag();
            channel.add(new RawKeyframe(timestamp, easing, hasPre ? first : null,
                    hasPre ? readKeyframeVector() : first, hasPre));
        }
    }

    private RawMolangVector readKeyframeVector() throws IOException {
        Object x = molang(), y = molang(), z = molang();
        int absent = (x == null ? 1 : 0) | (y == null ? 2 : 0) | (z == null ? 4 : 0);
        return animationValues.vector(x instanceof Float f ? f : 0, y instanceof Float f ? f : 0,
                z instanceof Float f ? f : 0, x instanceof String s ? s : null, y instanceof String s ? s : null,
                z instanceof String s ? s : null, absent);
    }

    private Object molang() throws IOException {
        return switch (ranged(0, 2, "Molang type")) {
            case 1 -> floating();
            case 2 -> text();
            default -> null;
        };
    }

    private RawAnimationControllerFile readControllerFile(String hash) throws IOException {
        var file = new RawAnimationControllerFile();
        file.hash = hash;
        for (int i = 0, count = count(); i < count; i++) {
            var controller = new RawAnimationController();
            controller.animationName = text();
            controller.initialState = text();
            var states = new HashSet<String>();
            for (int j = 0, stateCount = count(); j < stateCount; j++) {
                var state = new RawControllerState();
                state.name = text();
                if (!states.add(state.name)) throw malformed("duplicate controller state " + state.name);
                state.animations = pairs();
                state.transitions = pairs();
                state.onEntry = strings();
                state.onExit = strings();
                if (format < 15 || flag()) state.blendTransitionValue = floating();
                else state.blendTransitions = readMap(this::floating, this::floating);
                state.blendViaShortestPath = bool();
                if (format >= 28) state.soundEffects = strings();
                controller.states.add(state);
            }
            putUnique(file.controllers, controller.animationName, controller);
        }
        return file;
    }

    private RawTexture readTexture(boolean hasHashes) throws IOException {
        String hash = hasHashes ? sourceHash() : "";
        RawImage base = readImage();
        var texture = new RawTexture();
        texture.hash = hash;
        texture.data = base.data;
        texture.width = base.width;
        texture.height = base.height;
        texture.imageFormat = base.format;
        texture.unknownFlag = base.unknownFlag;
        if (format >= 3) {
            var types = new HashSet<Integer>();
            for (int i = 0, count = count(2); i < count; i++) {
                var layer = new RawTexture.SubTexture();
                layer.specularType = ranged(1, 2, "PBR type");
                if (!types.add(layer.specularType)) throw malformed("duplicate PBR texture type");
                layer.hash = hasHashes ? sourceHash() : "";
                RawImage image = readImage();
                layer.data = image.data;
                layer.width = image.width;
                layer.height = image.height;
                layer.imageFormat = image.format;
                layer.unknownFlag = image.unknownFlag;
                texture.subTextures.add(layer);
            }
        }
        return texture;
    }

    private RawImage readImage() throws IOException {
        var image = new RawImage();
        image.data = bytes(MAX_IMAGE_BYTES);
        image.width = ranged(1, 4096, "image width");
        image.height = ranged(1, 4096, "image height");
        image.format = format >= 23 ? ranged(1, 5, "image encoding") : 1;
        image.unknownFlag = format >= 23 ? ranged(1, 1, "image frame count") : 1;
        if (image.format == 1) {
            if ((long) image.width * image.height * 4 != image.data.length) throw malformed("invalid RGBA image size");
            image.format = -1;
        } else if (!YSMFolderDeserializer.matchesImageMetadata(image.data, image.format, image.width, image.height)) {
            throw malformed("inconsistent encoded image metadata");
        }
        return image;
    }

    private Map<String, RawImage> readImages() throws IOException {
        Map<String, RawImage> images = readMap(this::text, this::readImage);
        images.forEach((name, image) -> image.name = name);
        return images;
    }

    private void bindAvatars(Map<String, RawImage> avatars) throws IOException {
        if (avatars.isEmpty()) return;
        var used = new HashSet<String>();
        for (var author : model.metadata.authors) {
            RawImage image = avatars.get(author.name);
            if (image != null) {
                author.avatarImage = image;
                author.avatar = image.name;
                used.add(image.name);
            }
        }
        if (used.size() != avatars.size()) throw malformed("author avatar has no matching author name");
    }

    private void readMetadata() throws IOException {
        var metadata = model.metadata;
        metadata.name = text();
        metadata.tips = text();
        metadata.licenseType = text();
        metadata.licenseDescription = text();
        for (int i = 0, count = count(); i < count; i++) {
            var author = new RawMetadata.Author();
            author.name = text();
            author.role = text();
            author.contacts = stringMap();
            author.comment = text();
            metadata.authors.add(author);
        }
        metadata.links = stringMap();
    }

    private void readProperties() throws IOException {
        var properties = model.properties;
        properties.heightScale = floating();
        properties.widthScale = floating();
        properties.extraAnimations = stringMap();
        if (format >= 12) {
            for (int i = 0, count = count(); i < count; i++) {
                var button = new ExtraAnimationButton();
                button.id = text();
                button.name = text();
                text(); // legacy button sound
                for (int j = 0, forms = count(); j < forms; j++) {
                    var form = new ConfigForm();
                    form.type = text();
                    form.title = text();
                    form.description = text();
                    form.defaultValue = text();
                    form.step = floating();
                    form.min = floating();
                    form.max = floating();
                    form.labels = stringMap();
                    button.forms.add(form);
                }
                properties.extraAnimationButtons.add(button);
            }
            for (int i = 0, count = count(); i < count; i++) {
                var group = new ExtraAnimationClassify();
                group.id = text();
                group.extras = stringMap();
                properties.extraAnimationClassifies.add(group);
            }
        }
        properties.defaultTexture = text();
        properties.previewAnimation = text();
        properties.isFree = bool();
        if (format >= 8) properties.renderLayersFirst = bool();
        if (format >= 13) properties.allCutout = bool();
        if (format >= 14) properties.disablePreviewRotation = bool();
        if (format >= 17) properties.guiNoLighting = bool();
        if (format >= 32) bool(); // V3 stores instruction units already split or merged by its writer.
        if (format >= 20) {
            properties.guiForeground = text();
            properties.guiBackground = text();
        }
    }

    private void readExportInfo() throws IOException {
        model.footer.unkInt1 = 1;
        model.footer.rand = text();
        model.footer.time = varint(10, 1);
        model.footer.extra = text();
    }

    private Map<String, String> stringMap() throws IOException {
        return readMap(this::text, this::text);
    }

    private List<String> strings() throws IOException {
        var values = new ArrayList<String>();
        for (int i = 0, count = count(); i < count; i++) values.add(text());
        return values;
    }

    private List<Map.Entry<String, String>> pairs() throws IOException {
        var values = new ArrayList<Map.Entry<String, String>>();
        for (int i = 0, count = count(); i < count; i++) values.add(new java.util.AbstractMap.SimpleEntry<>(text(), text()));
        return values;
    }

    private <K, V> Map<K, V> readMap(ValueReader<K> key, ValueReader<V> value) throws IOException {
        var result = new LinkedHashMap<K, V>();
        for (int i = 0, count = count(); i < count; i++) {
            K name = key.read();
            putUnique(result, name, value.read());
        }
        return result;
    }

    private <K, V> void putUnique(Map<K, V> map, K key, V value) throws IOException {
        if (map.containsKey(key)) throw malformed("duplicate map key " + key);
        map.put(key, value);
    }

    private int count() throws IOException {
        return count(input.remaining());
    }

    private int count(int limit) throws IOException {
        return ranged(0, Math.min(limit, input.remaining()), "collection size");
    }

    private boolean flag() throws IOException {
        return ranged(0, 1, "optional tag") == 1;
    }

    private boolean bool() throws IOException {
        int value = unsignedByte();
        if (value > 1) throw malformed("invalid boolean");
        return value == 1;
    }

    private int ranged(int min, int max, String field) throws IOException {
        int value = number();
        if (value < min || value > max) throw malformed("invalid " + field + ": " + value);
        return value;
    }

    private int number() throws IOException {
        return (int) varint(5, 15);
    }

    private long varint(int maxBytes, int lastByteMask) throws IOException {
        long value = 0;
        for (int i = 0; i < maxBytes; i++) {
            int next = unsignedByte();
            if (i == maxBytes - 1 && next > lastByteMask) throw malformed("varint overflow");
            value |= (long) (next & 127) << (7 * i);
            if (next < 128) {
                if (i > 0 && next == 0) throw malformed("noncanonical varint");
                return value;
            }
        }
        throw malformed("unterminated varint");
    }

    private int unsignedByte() throws IOException {
        requireBytes(1);
        return Byte.toUnsignedInt(input.get());
    }

    private float floating() throws IOException {
        requireBytes(Float.BYTES);
        return input.getFloat();
    }

    private void readVector(float[] values) throws IOException {
        for (int i = 0; i < values.length; i++) values[i] = floating();
    }

    private String text() throws IOException {
        return string(true);
    }

    private String sourceHash() throws IOException {
        return string(false);
    }

    private String string(boolean utf8) throws IOException {
        int size = count(MAX_STRING_BYTES);
        int offset = input.position();
        requireBytes(size);
        String text = new String(input.array(), offset, size, StandardCharsets.UTF_8);
        if (utf8 && text.indexOf('\uFFFD') >= 0) {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input.array(), offset, size));
        }
        input.position(offset + size);
        return text;
    }

    private byte[] bytes(int limit) throws IOException {
        int size = count(limit);
        int offset = input.position();
        requireBytes(size);
        input.position(offset + size);
        return Arrays.copyOfRange(input.array(), offset, offset + size);
    }

    private void requireBytes(int size) throws IOException {
        if (size > input.remaining()) throw malformed("truncated plaintext");
    }

    private IOException malformed(String message) {
        return new IOException("Invalid YSM V3 at byte " + input.position() + ": " + message);
    }

    private static int compareCodePoints(String left, String right) {
        int index = 0;
        while (index < left.length() && index < right.length()) {
            int a = left.codePointAt(index);
            int b = right.codePointAt(index);
            if (a != b) return Integer.compare(a, b);
            index += Character.charCount(a);
        }
        return Integer.compare(left.length(), right.length());
    }

    private record TextureHashes(String base, Map<Integer, String> layers) {}

    @FunctionalInterface
    private interface ValueReader<T> {
        T read() throws IOException;
    }
}
