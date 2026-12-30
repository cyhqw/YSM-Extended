package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonIOException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.MalformedJsonException;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Stream;

import static com.elfmcys.yesstevemodel.util.DigestUtil.md5Hex;
import static com.elfmcys.yesstevemodel.util.DigestUtil.md5Digest;
import static com.elfmcys.yesstevemodel.util.DigestUtil.sha256Hex;
import static com.elfmcys.yesstevemodel.util.DigestUtil.sha256Digest;

public class YSMFolderDeserializer implements AutoCloseable {
    private final Map<String, String> readFilesMd5Map = new TreeMap<>();
    private String finalFolderHash;
    private final Path rootPath;
    private final RawYsmModel model;
    private final FolderAnimationParser animations = new FolderAnimationParser();

    private final Map<String, byte[]> inMemoryFiles;
    private final @Nullable Map<String, String> scannedResources;

    public YSMFolderDeserializer(Path sourcePath) throws IOException {
        this(sourcePath, null);
    }

    /** Ordered names and optional content digests borrowed from this source scan. */
    public YSMFolderDeserializer(Path sourcePath, @Nullable Map<String, String> resources) throws IOException {
        if (!Files.exists(sourcePath)) {
            throw new FileNotFoundException("Model source not found: " + sourcePath);
        }

        if (!Files.isDirectory(sourcePath)) {
            throw new IllegalArgumentException("Expected model directory: " + sourcePath);
        }

        this.inMemoryFiles = null;
        this.scannedResources = resources;
        this.rootPath = sourcePath;
        this.model = new RawYsmModel();
        this.model.formatVersion = 65535;
    }

    public YSMFolderDeserializer(Map<String, byte[]> memoryFiles) {
        this.inMemoryFiles = memoryFiles;
        this.scannedResources = null;
        this.rootPath = null;
        this.model = new RawYsmModel();
        this.model.formatVersion = 65535;
    }

    private byte[] readResource(String relativePath) {
        if (relativePath == null || relativePath.isEmpty()) return null;
        ModelLoadCheckpoint.check();
        try {
            if (relativePath.startsWith("/")) {
                relativePath = relativePath.substring(1);
            }
            String normalizedPath = relativePath.replace('\\', '/');
            byte[] data = null;

            if (inMemoryFiles == null) {
                Path target = rootPath.resolve(relativePath);
                if (Files.exists(target) && Files.isRegularFile(target)) {
                    data = Files.readAllBytes(target);
                }
            } else {
                data = inMemoryFiles.get(normalizedPath);
            }

            if (data != null && !readFilesMd5Map.containsKey(normalizedPath)) {
                readFilesMd5Map.put(normalizedPath, md5Hex(data));
            }
            return data;

        } catch (Exception e) {
            System.err.println("[YSM] Warning: Failed to read resource: " + relativePath);
        }
        return null;
    }

    public RawYsmModel deserialize() {
        byte[] ysmJsonBytes = readResource("ysm.json");
        if (ysmJsonBytes != null) {  // https://ysm.cfpa.team/wiki/struct/#%E6%96%87%E4%BB%B6%E7%9B%AE%E5%BD%95%E7%BB%93%E6%9E%84
            JsonObject ysmJson = parseJson(ysmJsonBytes);
            parseYsmJson(ysmJson);
        } else parseLegacyFormat();

        parseGlobalResources();

        this.finalFolderHash = calculateFinalFolderHash();
        model.properties.sha256 = finalFolderHash;

        model.footer.version = 65535;
        return model;
    }

    @Override
    public void close() throws IOException {
        if (inMemoryFiles != null) inMemoryFiles.clear();
    }

    private void parseYsmJson(JsonObject ysmJson) {
        if (ysmJson.has("metadata")) parseMetadata(ysmJson.getAsJsonObject("metadata"));
        if (ysmJson.has("properties")) parseProperties(ysmJson.getAsJsonObject("properties"));
        if (ysmJson.has("files")) {
            JsonObject files = ysmJson.getAsJsonObject("files");
            if (files.has("player")) parseMainEntity(files.getAsJsonObject("player"));
            if (files.has("vehicles")) parseSubEntities(files.get("vehicles"), model.vehicles);
            if (files.has("projectiles")) parseSubEntities(files.get("projectiles"), model.projectiles);
        }
    }

    private void parseMetadata(JsonObject metaObj) {
        model.metadata.name = getStr(metaObj, "name", "");
        model.metadata.tips = getStr(metaObj, "tips", "");
        if (metaObj.has("license") && metaObj.get("license").isJsonObject()) {
            JsonObject licObj = metaObj.getAsJsonObject("license");
            model.metadata.licenseType = getStr(licObj, "type", "");
            model.metadata.licenseDescription = getStr(licObj, "desc", "");
        }

        if (metaObj.has("authors") && metaObj.get("authors").isJsonArray()) {
            for (JsonElement elem : metaObj.getAsJsonArray("authors")) {
                if (!elem.isJsonObject()) continue;
                JsonObject authorObj = elem.getAsJsonObject();
                RawYsmModel.RawMetadata.Author author = new RawYsmModel.RawMetadata.Author();
                author.name = getStr(authorObj, "name", "");
                author.role = getStr(authorObj, "role", "");
                author.comment = getStr(authorObj, "comment", "");

                if (authorObj.has("contact") && authorObj.get("contact").isJsonObject()) {
                    for (Map.Entry<String, JsonElement> cEntry : authorObj.getAsJsonObject("contact").entrySet()) {
                        author.contacts.put(cEntry.getKey(), cEntry.getValue().getAsString());
                    }
                }

                if (authorObj.has("avatar")) {
                    String avatarPath = getStr(authorObj, "avatar", "");
                    if (!avatarPath.isEmpty()) {
                        byte[] avatarData = readResource(avatarPath);
                        if (avatarData != null) {
                            ImageMeta meta = parseImageMeta(avatarData, avatarPath);
                            RawYsmModel.RawImage img = new RawYsmModel.RawImage();
                            img.width = meta.width();
                            img.height = meta.height();
                            img.format = meta.format();
                            img.name = author.name;
                            img.data = avatarData;
                            img.unknownFlag = 1;

                            author.avatar = avatarPath;
                            author.avatarImage = img;
                        }
                    }
                }
                model.metadata.authors.add(author);
            }
        }

        if (metaObj.has("link") && metaObj.get("link").isJsonObject()) {
            for (Map.Entry<String, JsonElement> linkEntry : metaObj.getAsJsonObject("link").entrySet()) {
                model.metadata.links.put(linkEntry.getKey(), linkEntry.getValue().getAsString());
            }
        }
    }

    private void parseProperties(JsonObject propsObj) {
        model.properties.widthScale = (float) getDouble(propsObj, "width_scale", 0.7);
        model.properties.heightScale = (float) getDouble(propsObj, "height_scale", 0.7);
        model.properties.defaultTexture = getStr(propsObj, "default_texture", "default");
        model.properties.previewAnimation = getStr(propsObj, "preview_animation", "");
        model.properties.isFree = getBool(propsObj, "free", false);
        model.properties.renderLayersFirst = getBool(propsObj, "render_layers_first", false);
        model.properties.allCutout = getBool(propsObj, "all_cutout", false);
        model.properties.disablePreviewRotation = getBool(propsObj, "disable_preview_rotation", false);
        model.properties.guiNoLighting = getBool(propsObj, "gui_no_lighting", false);
        model.properties.mergeMultilineExpr = getBool(propsObj, "merge_multiline_expr", false);
        model.properties.guiForeground = getStr(propsObj, "gui_foreground", "");
        model.properties.guiBackground = getStr(propsObj, "gui_background", "");
        if (propsObj.has("extra_animation") && propsObj.get("extra_animation").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : propsObj.getAsJsonObject("extra_animation").entrySet()) {
                model.properties.extraAnimations.put(entry.getKey(), entry.getValue().getAsString());
            }
        }

        if (propsObj.has("extra_animation_classify") && propsObj.get("extra_animation_classify").isJsonArray()) {
            for (JsonElement elem : propsObj.getAsJsonArray("extra_animation_classify")) {
                if (!elem.isJsonObject()) continue;
                JsonObject clsObj = elem.getAsJsonObject();
                RawYsmModel.ExtraAnimationClassify classify = new RawYsmModel.ExtraAnimationClassify();
                classify.id = getStr(clsObj, "id", "");
                if (clsObj.has("extra_animation") && clsObj.get("extra_animation").isJsonObject()) {
                    for (Map.Entry<String, JsonElement> entry : clsObj.getAsJsonObject("extra_animation").entrySet()) {
                        classify.extras.put(entry.getKey(), entry.getValue().getAsString());
                    }
                }
                model.properties.extraAnimationClassifies.add(classify);
            }
        }

        if (propsObj.has("extra_animation_buttons") && propsObj.get("extra_animation_buttons").isJsonArray()) {
            for (JsonElement elem : propsObj.getAsJsonArray("extra_animation_buttons")) {
                if (!elem.isJsonObject()) continue;
                JsonObject btnObj = elem.getAsJsonObject();
                RawYsmModel.ExtraAnimationButton btn = new RawYsmModel.ExtraAnimationButton();
                btn.id = getStr(btnObj, "id", "");
                btn.name = getStr(btnObj, "name", "");
                btn.description = getStr(btnObj, "description", "");

                if (btnObj.has("config_forms") && btnObj.get("config_forms").isJsonArray()) {
                    for (JsonElement formElem : btnObj.getAsJsonArray("config_forms")) {
                        if (!formElem.isJsonObject()) continue;
                        JsonObject formObj = formElem.getAsJsonObject();
                        RawYsmModel.ConfigForm form = new RawYsmModel.ConfigForm();
                        form.type = getStr(formObj, "type", "");
                        form.title = getStr(formObj, "title", "");
                        form.description = getStr(formObj, "description", "");
                        form.defaultValue = getStr(formObj, "value", "");
                        form.step = (float) getDouble(formObj, "step", 0);
                        form.min = (float) getDouble(formObj, "min", 0);
                        form.max = (float) getDouble(formObj, "max", 0);
                        if (formObj.has("labels") && formObj.get("labels").isJsonObject()) {
                            for (Map.Entry<String, JsonElement> lEntry : formObj.getAsJsonObject("labels").entrySet()) {
                                form.labels.put(lEntry.getKey(), lEntry.getValue().getAsString());
                            }
                        }
                        btn.forms.add(form);
                    }
                }
                model.properties.extraAnimationButtons.add(btn);
            }
        }

        loadGuiImage(model.properties.guiBackground, "gui_background");
        loadGuiImage(model.properties.guiForeground, "gui_foreground");
    }

    private void loadGuiImage(String path, String id) {
        if (path == null || path.isEmpty()) return;
        byte[] data = readResource(path);
        if (data == null) data = readResource("background/" + id + ".png");

        if (data != null) {
            ImageMeta meta = parseImageMeta(data, path);
            RawYsmModel.RawImage img = new RawYsmModel.RawImage();
            img.width = meta.width();
            img.height = meta.height();
            img.format = meta.format();
            img.name = id;
            img.data = data;
            img.unknownFlag = 1;
            model.properties.backgroundImages.add(img);
        }
    }

    private void parseMainEntity(JsonObject playerObj) {
        if (playerObj.has("model") && playerObj.get("model").isJsonObject()) {
            JsonObject modelObj = playerObj.getAsJsonObject("model");
            if (modelObj.has("main")) {
                model.mainEntity.mainModel = parseGeometry(modelObj.get("main").getAsString(), 1);
            }
            if (modelObj.has("arm")) {
                model.mainEntity.armModel = parseGeometry(modelObj.get("arm").getAsString(), 2);
            }
        }

        if (playerObj.has("texture")) {
            JsonElement texElem = playerObj.get("texture");
            Iterable<JsonElement> texArr = texElem.isJsonArray() ? texElem.getAsJsonArray() : Collections.singletonList(texElem);
            for (JsonElement elem : texArr) {
                String texPath = null;
                if (elem.isJsonPrimitive()) {
                    texPath = elem.getAsString();
                } else if (elem.isJsonObject() && elem.getAsJsonObject().has("uv")) {
                    texPath = elem.getAsJsonObject().get("uv").getAsString();
                }
                if (texPath == null) continue;

                byte[] texData = readResource(texPath);
                if (texData != null) {
                    ImageMeta meta = parseImageMeta(texData, texPath);
                    RawYsmModel.RawTexture rt = new RawYsmModel.RawTexture();
                    rt.hash = sha256Hex(texData); // 计算原始数据的 hash
                    rt.width = meta.width();
                    rt.height = meta.height();
                    rt.imageFormat = meta.format();
                    rt.name = extractFileName(texPath);
                    rt.data = texData;
                    rt.unknownFlag = 1;

                    if (elem.isJsonObject()) {
                        JsonObject obj = elem.getAsJsonObject();
                        if (obj.has("specular")) {
                            byte[] spData = readResource(obj.get("specular").getAsString());
                            if (spData != null) {
                                ImageMeta spMeta = parseImageMeta(spData, "specular");
                                RawYsmModel.RawTexture.SubTexture sub = new RawYsmModel.RawTexture.SubTexture();
                                sub.specularType = 2;
                                sub.data = spData;
                                sub.unknownFlag = 1;
                                sub.hash = sha256Hex(spData);
                                sub.width = spMeta.width();
                                sub.height = spMeta.height();
                                sub.imageFormat = spMeta.format();
                                rt.subTextures.add(sub);
                            }
                        }
                        if (obj.has("normal")) {
                            byte[] nrData = readResource(obj.get("normal").getAsString());
                            if (nrData != null) {
                                ImageMeta nrMeta = parseImageMeta(nrData, "normal");
                                RawYsmModel.RawTexture.SubTexture sub = new RawYsmModel.RawTexture.SubTexture();
                                sub.specularType = 1;
                                sub.data = nrData;
                                sub.unknownFlag = 1;
                                sub.hash = sha256Hex(nrData);
                                sub.width = nrMeta.width();
                                sub.height = nrMeta.height();
                                sub.imageFormat = nrMeta.format();
                                rt.subTextures.add(sub);
                            }
                        }
                    }
                    model.mainEntity.textures.put(rt.name, rt);
                }
            }
        }

        if (playerObj.has("animation") && playerObj.get("animation").isJsonObject()) {
            JsonObject animObj = playerObj.getAsJsonObject("animation");
            for (Map.Entry<String, JsonElement> entry : animObj.entrySet()) {
                var file = parseAnimations(entry.getValue().getAsString(), getAnimTypeFromKey(entry.getKey()));
                if (file != null) model.mainEntity.animationFiles.put(entry.getKey(), file);
            }
        }
        if (playerObj.has("animation_controllers") && playerObj.get("animation_controllers").isJsonArray()) {
            for (JsonElement acElem : playerObj.getAsJsonArray("animation_controllers")) {
                String acPath = acElem.getAsString();
                byte[] acData = readResource(acPath);
                if (acData != null) {
                    String acHash = sha256Hex(acData);
                    RawYsmModel.RawAnimationControllerFile acFile = new RawYsmModel.RawAnimationControllerFile();
                    acFile.name = extractFileName(acPath);
                    acFile.hash = acHash;
                    acFile.controllers = FolderAnimationParser.parseControllers(parseJson(acData));
                    model.mainEntity.animationControllerFiles.add(acFile);
                }
            }
        }
    }

    private void parseSubEntities(JsonElement sectionElem, List<RawYsmModel.RawSubEntity> targetList) {
        if (!sectionElem.isJsonArray() && !sectionElem.isJsonObject()) return;

        int index = 0;
        if (sectionElem.isJsonObject()) {
            JsonObject mapObj = sectionElem.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : mapObj.entrySet()) {
                if (entry.getValue().isJsonObject()) {
                    JsonObject item = entry.getValue().getAsJsonObject();
                    RawYsmModel.RawSubEntity sub = parseSubEntityItem(item, index++);
                    sub.matchIds = new String[]{entry.getKey()};
                    targetList.add(sub);
                }
            }
        } else if (sectionElem.isJsonArray()) {
            for (JsonElement e : sectionElem.getAsJsonArray()) {
                if (e.isJsonObject()) {
                    JsonObject item = e.getAsJsonObject();
                    RawYsmModel.RawSubEntity sub = parseSubEntityItem(item, index++);

                    if (item.has("match")) {
                        JsonElement match = item.get("match");
                        if (match.isJsonArray()) {
                            JsonArray mArr = match.getAsJsonArray();
                            sub.matchIds = new String[mArr.size()];
                            for (int i = 0; i < mArr.size(); i++) sub.matchIds[i] = mArr.get(i).getAsString();
                        } else if (match.isJsonPrimitive()) {
                            sub.matchIds = new String[]{match.getAsString()};
                        }
                    } else {
                        sub.matchIds = new String[0];
                    }
                    targetList.add(sub);
                }
            }
        }
    }

    private RawYsmModel.RawSubEntity parseSubEntityItem(JsonObject item, int index) {
        RawYsmModel.RawSubEntity sub = new RawYsmModel.RawSubEntity();

        if (item.has("model")) {
            sub.model = parseGeometry(item.get("model").getAsString(), 3);
        }

        if (item.has("texture")) {
            JsonElement texElem = item.get("texture");
            String texPath = null;

            if (texElem.isJsonPrimitive()) {
                texPath = texElem.getAsString();
            } else if (texElem.isJsonObject() && texElem.getAsJsonObject().has("uv")) {
                texPath = texElem.getAsJsonObject().get("uv").getAsString();
            }

            if (texPath != null) {
                byte[] texData = readResource(texPath);
                if (texData != null) {
                    ImageMeta meta = parseImageMeta(texData, texPath);
                    RawYsmModel.RawTexture rt = new RawYsmModel.RawTexture();
                    rt.hash = sha256Hex(texData);
                    rt.width = meta.width();
                    rt.height = meta.height();
                    rt.imageFormat = meta.format();
                    rt.name = "base_texture_" + index;
                    rt.data = texData;
                    rt.unknownFlag = 1;

                    // specular与normal texture
                    if (texElem.isJsonObject()) {
                        JsonObject obj = texElem.getAsJsonObject();
                        if (obj.has("specular")) {
                            byte[] spData = readResource(obj.get("specular").getAsString());
                            if (spData != null) {
                                ImageMeta spMeta = parseImageMeta(spData, "specular");
                                RawYsmModel.RawTexture.SubTexture subTex = new RawYsmModel.RawTexture.SubTexture();
                                subTex.specularType = 2; // 2为specular
                                subTex.data = spData;
                                subTex.unknownFlag = 1;
                                subTex.hash = sha256Hex(spData);
                                subTex.width = spMeta.width();
                                subTex.height = spMeta.height();
                                subTex.imageFormat = spMeta.format();
                                rt.subTextures.add(subTex);
                            }
                        }
                        if (obj.has("normal")) {
                            byte[] nrData = readResource(obj.get("normal").getAsString());
                            if (nrData != null) {
                                ImageMeta nrMeta = parseImageMeta(nrData, "normal");
                                RawYsmModel.RawTexture.SubTexture subTex = new RawYsmModel.RawTexture.SubTexture();
                                subTex.specularType = 1; // 1为normal
                                subTex.data = nrData;
                                subTex.unknownFlag = 1;
                                subTex.hash = sha256Hex(nrData);
                                subTex.width = nrMeta.width();
                                subTex.height = nrMeta.height();
                                subTex.imageFormat = nrMeta.format();
                                rt.subTextures.add(subTex);
                            }
                        }
                    }
                    sub.textures.put(rt.name, rt);
                }
            }
        }

        if (item.has("animation")) {
            var file = parseAnimations(item.get("animation").getAsString(), getAnimTypeFromKey("extra"));
            if (file != null) sub.animationFiles.put("sub_anim", file);
        }

        if (item.has("controller")) {
            String acPath = item.get("controller").getAsString();
            byte[] acData = readResource(acPath);
            if (acData != null) {
                String acHash = sha256Hex(acData);
                RawYsmModel.RawAnimationControllerFile acFile = new RawYsmModel.RawAnimationControllerFile();
                acFile.name = extractFileName(acPath);
                acFile.hash = acHash;
                acFile.controllers = FolderAnimationParser.parseControllers(parseJson(acData));
                sub.animationControllerFiles.add(acFile);
            }
        }
        return sub;
    }

    private @Nullable RawYsmModel.RawGeometry parseGeometry(String path, int modelType) {
        var file = readJsonResource(path, reader -> FolderGeometryParser.parse(reader, modelType));
        if (file == null) return null;
        var geometry = file.value().geometry();
        if (geometry.modelType != 0) geometry.sha256 = file.hash();
        parseLegacyMetadata(file.value().legacyMetadata(), false);
        return geometry;
    }

    private @Nullable RawYsmModel.RawAnimationFile parseAnimations(String path, int type) {
        var file = readJsonResource(path, animations::parseAnimations);
        if (file == null) return null;
        file.value().animType = type;
        file.value().fileHash = file.hash();
        return file.value();
    }

    private record JsonResource<T>(T value, String hash) {}

    @FunctionalInterface
    private interface ResourceParser<T> {
        T read(JsonReader reader) throws IOException;
    }

    private @Nullable InputStream openResource(String path) throws IOException {
        if (inMemoryFiles != null) {
            byte[] data = inMemoryFiles.get(path);
            return data == null ? null : new ByteArrayInputStream(data);
        }
        Path file = rootPath.resolve(path);
        return Files.isRegularFile(file) ? Files.newInputStream(file) : null;
    }

    private <T> @Nullable JsonResource<T> readJsonResource(String path, ResourceParser<T> parser) {
        if (path.isEmpty()) return null;
        ModelLoadCheckpoint.check();
        if (path.startsWith("/")) path = path.substring(1);
        String name = path.replace('\\', '/');
        try (var input = openResource(name)) {
            if (input == null) return null;
            MessageDigest sha = sha256Digest();
            MessageDigest md5 = readFilesMd5Map.containsKey(name) ? null : md5Digest();
            InputStream source = new DigestInputStream(input, sha);
            if (md5 != null) source = new DigestInputStream(source, md5);
            try (var reader = new JsonReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
                reader.setStrictness(Strictness.LENIENT);
                T value = parser.read(reader);
                // Match JsonParser.parseReader(Reader) when checking for trailing content.
                reader.setStrictness(Strictness.LEGACY_STRICT);
                if (reader.peek() != JsonToken.END_DOCUMENT) throw new JsonSyntaxException("Trailing data in " + name);
                if (md5 != null) readFilesMd5Map.put(name, HexFormat.of().formatHex(md5.digest()));
                return new JsonResource<>(value, HexFormat.of().formatHex(sha.digest()));
            }
        } catch (MalformedJsonException | EOFException error) {
            throw new JsonSyntaxException("Could not read " + name, error);
        } catch (InvalidPathException | IOException | JsonIOException error) {
            System.err.println("[YSM] Warning: Failed to read resource: " + name);
            return null;
        }
    }

    private static JsonObject parseJson(byte[] data) {
        return JsonParser.parseReader(new InputStreamReader(new ByteArrayInputStream(data), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private void parseGlobalResources() {
        if (inMemoryFiles != null) {
            for (Map.Entry<String, byte[]> entry : inMemoryFiles.entrySet()) {
                processGlobalResourceFile(entry.getKey(), entry.getValue());
            }
            return;
        }
        try (Stream<String> names = scannedResources != null ? scannedResources.keySet().stream() : Files.walk(rootPath)
                .filter(Files::isRegularFile).map(path -> rootPath.relativize(path).toString().replace('\\', '/'))) {
            byte[] hashBuffer = new byte[8192];
            names.forEach(name -> {
                if (isGlobalResourceFile(name)) {
                    byte[] data = readResource(name);
                    if (data != null) processGlobalResourceFile(name, data);
                } else if (!readFilesMd5Map.containsKey(name)) {
                    // Parsed files use the bytes actually consumed, even if they changed after discovery.
                    String scanned = scannedResources == null ? null : scannedResources.get(name);
                    if (scanned == null) hashUnreferencedFile(name, rootPath.resolve(name), hashBuffer);
                    else readFilesMd5Map.put(name, scanned);
                }
            });
        } catch (IOException e) {
            System.err.println("[YSM] Warning: Failed to scan global resources. " + e.getMessage());
        }
    }

    private static boolean isGlobalResourceFile(String path) {
        return path.startsWith("sounds/") || path.endsWith(".ogg")
                || path.startsWith("lang/") && path.endsWith(".json")
                || path.startsWith("functions/") && path.endsWith(".molang");
    }

    private void hashUnreferencedFile(String relativePath, Path path, byte[] buffer) {
        try (var input = Files.newInputStream(path)) {
            MessageDigest digest = md5Digest();
            int read;
            while ((read = input.read(buffer)) >= 0) {
                ModelLoadCheckpoint.check();
                if (read > 0) digest.update(buffer, 0, read);
            }
            readFilesMd5Map.put(relativePath, HexFormat.of().formatHex(digest.digest()));
        } catch (IOException error) {
            System.err.println("[YSM] Warning: Failed to read resource: " + relativePath);
        }
    }

    private void processGlobalResourceFile(String relativePath, byte[] data) {
        if (relativePath.startsWith("sounds/") || relativePath.endsWith(".ogg")) {
            String soundName = extractFileName(relativePath);
            String hash = sha256Hex(data);
            model.soundFiles.put(soundName, new RawYsmModel.RawDataFile(hash, data));
        }
        else if (relativePath.startsWith("lang/") && relativePath.endsWith(".json")) {
            String locale = relativePath.substring("lang/".length(), relativePath.length() - 5);
            try {
                String hash = sha256Hex(data);
                JsonObject langJson = parseJson(data);
                Map<String, String> langMap = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> langEntry : langJson.entrySet()) {
                    if (langEntry.getValue().isJsonPrimitive()) {
                        langMap.put(langEntry.getKey(), langEntry.getValue().getAsString());
                    }
                }
                model.languageFiles.put(locale, new RawYsmModel.RawLanguageFile(hash, langMap));
            } catch (Exception ignored) {}
        }
        else if (relativePath.startsWith("functions/") && relativePath.endsWith(".molang")) {
            String fnName = extractFileName(relativePath);
            String hash = sha256Hex(data);
            model.functionFiles.put(fnName, new RawYsmModel.RawTextFile(hash, data));
        }
    }


    private record ImageMeta(int width, int height, int format) {}

    static boolean matchesImageMetadata(byte[] data, int format, int width, int height) {
        try {
            ImageMeta meta = parseImageMeta(data, "YSM V3");
            return meta.format() == format && meta.width() == width && meta.height() == height;
        } catch (RuntimeException invalid) {
            return false;
        }
    }


    private static ImageMeta parseImageMeta(byte[] data, String path) {
        if (data == null || data.length < 8) {
            throw new RuntimeException("Invalid image data. File too small: " + path);
        }

        int format = detectFormat(data);
        if (format == 0) {
            throw new RuntimeException("Unsupported image format for: " + path);
        }

        if (format == 2 && data.length >= 24) {
            int w = ((data[16] & 0xFF) << 24) | ((data[17] & 0xFF) << 16) | ((data[18] & 0xFF) << 8) | (data[19] & 0xFF);
            int h = ((data[20] & 0xFF) << 24) | ((data[21] & 0xFF) << 16) | ((data[22] & 0xFF) << 8) | (data[23] & 0xFF);
            return new ImageMeta(w, h, format);
        }

        try {
            if (format == 1 || format == 3) {
                try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
                    Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                    if (readers.hasNext()) {
                        ImageReader reader = readers.next();
                        try {
                            reader.setInput(input, true, true);
                            return new ImageMeta(reader.getWidth(0), reader.getHeight(0), format);
                        } finally {
                            reader.dispose();
                        }
                    }
                }
            } else if (format == 4 || format == 5) {
                var dimensions = TextureImageDecoder.dimensions(data, format);
                if (dimensions.width > 0 && dimensions.height > 0) {
                    return new ImageMeta(dimensions.width, dimensions.height, format);
                }
            }
            throw new RuntimeException("Failed to decode image dimensions for: " + path);
        } catch (Exception e) {
            throw new RuntimeException("Error processing image: " + path, e);
        }
    }

    public static int detectFormat(byte[] data) {
        if (data.length >= 2 && data[0] == 0x42 && data[1] == 0x4D) return 1; // 'BM'
        if (data.length >= 8 && (data[0] & 0xFF) == 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47) return 2; // PNG
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8) return 3; // JPEG
        if (data.length >= 12 && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F' && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') return 4; // WEBP RIFF...WEBP
        if (data.length >= 12 && data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p') return 5; // AVIF ftyp
        return 0;
    }

    public static int getAnimTypeFromKey(String key) {
        return switch (key) {
            case "main" -> 1;
            case "arm" -> 2;
            case "extra" -> 3;
            case "tac" -> 4;
            case "arrow" -> 5;
            case "carryon" -> 6;
            case "parcool" -> 7;
            case "swem" -> 8;
            case "slashblade" -> 9;
            case "tlm" -> 10;
            case "fp.arm", "fp_arm" -> 11;
            case "immersive_melodies" -> 12;
            case "irons_spell_books" -> 13;
            default -> 0;
        };
    }

    public static String getAnimKeyFromType(int type) {
        return switch (type) {
            case 1 -> "main";
            case 2 -> "arm";
            case 3 -> "extra";
            case 4 -> "tac";
            case 5 -> "arrow";
            case 6 -> "carryon";
            case 7 -> "parcool";
            case 8 -> "swem";
            case 9 -> "slashblade";
            case 10 -> "tlm";
            case 11 -> "fp_arm";
            case 12 -> "immersive_melodies";
            case 13 -> "irons_spell_books";
            default -> "unknown";
        };
    }

    private static String getStr(JsonObject obj, String key, String def) {
        return obj.has(key) ? obj.get(key).getAsString() : def;
    }

    private static boolean getBool(JsonObject obj, String key, boolean def) {
        return obj.has(key) ? obj.get(key).getAsBoolean() : def;
    }

    private static double getDouble(JsonObject obj, String key, double def) {
        return obj.has(key) ? obj.get(key).getAsDouble() : def;
    }

    private static String extractFileName(String fullPath) {
        String name = fullPath;
        int lastSlash = name.lastIndexOf('/');
        if (lastSlash >= 0) name = name.substring(lastSlash + 1);
        int dotIdx = name.lastIndexOf('.');
        if (dotIdx >= 0) name = name.substring(0, dotIdx);
        return name;
    }

    private String calculateFinalFolderHash() {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            for (Map.Entry<String, String> entry : readFilesMd5Map.entrySet()) {
                digest.update(entry.getKey().getBytes(StandardCharsets.UTF_8));
                digest.update(entry.getValue().getBytes(StandardCharsets.UTF_8));
            }
            byte[] hash = digest.digest();
            StringBuilder hexString = new StringBuilder(32);
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public String getFolderHash() {
        return finalFolderHash;
    }

    private void parseLegacyFormat() {
        List<String> pngFiles = new ArrayList<>();
        if (inMemoryFiles != null) {
            for (String pathKey : inMemoryFiles.keySet()) {
                if (pathKey.endsWith(".png") && !pathKey.contains("/")) {
                    pngFiles.add(pathKey);
                }
            }
        } else {
            try (Stream<Path> stream = Files.list(rootPath)) {
                stream.filter(Files::isRegularFile).forEach(path -> {
                    String fileName = path.getFileName().toString();
                    if (fileName.endsWith(".png")) {
                        pngFiles.add(fileName);
                    }
                });
            } catch (IOException e) { e.printStackTrace(); }
        }

        boolean hasMainTexture = false;
        for (String texName : pngFiles) {
            if (!texName.equals("arrow.png")) {
                hasMainTexture = true;
                break;
            }
        }

        if (!hasMainTexture) {
            throw new RuntimeException("Legacy model requires at least one texture.");
        }

        var arrowModel = parseGeometry("arrow.json", 3);
        if (arrowModel != null && !pngFiles.contains("arrow.png")) {
            throw new RuntimeException("arrow.json is present but arrow.png is missing.");
        }

        // 这个可能不存在
        byte[] infoData = readResource("info.json");
        if (infoData != null) {
            try {
                JsonObject infoObj = parseJson(infoData);
                parseLegacyMetadata(infoObj, true);
            } catch (Exception e) {
                System.err.println("Failed to parse info.json");
                e.printStackTrace();
            }
        }

        model.mainEntity.mainModel = parseGeometry("main.json", 1);
        model.mainEntity.armModel = parseGeometry("arm.json", 2);
        if (model.mainEntity.mainModel == null) throw new IllegalArgumentException("Legacy model missing main.json");
        if (model.mainEntity.armModel == null) throw new IllegalArgumentException("Legacy model missing arm.json");

        for (String texName : pngFiles) {
            if (texName.equals("arrow.png")) continue;
            byte[] texData = readResource(texName);
            if (texData != null) {
                ImageMeta meta = parseImageMeta(texData, texName);
                RawYsmModel.RawTexture rt = new RawYsmModel.RawTexture();
                rt.hash = sha256Hex(texData);
                rt.width = meta.width();
                rt.height = meta.height();
                rt.imageFormat = meta.format();
                rt.name = extractFileName(texName);
                rt.data = texData;
                rt.unknownFlag = 1;
                model.mainEntity.textures.put(rt.name, rt);
            }
        }

        if (!model.mainEntity.textures.isEmpty()) {
            model.properties.defaultTexture = model.mainEntity.textures.keySet().iterator().next();
        }

        String[] animFiles = {"main.animation.json", "arm.animation.json", "extra.animation.json", "tac.animation.json", "carryon.animation.json", "slashblade.animation.json", "tlm.animation.json"};
        for (String fileName : animFiles) {
            String animKey = fileName.substring(0, fileName.length() - ".animation.json".length());
            var file = parseAnimations(fileName, getAnimTypeFromKey(animKey));
            if (file != null) model.mainEntity.animationFiles.put(animKey, file);
        }

        // 箭矢
        if (arrowModel != null) {
            RawYsmModel.RawSubEntity arrowSub = new RawYsmModel.RawSubEntity();
            arrowSub.matchIds = new String[]{"minecraft:arrow"};
            arrowSub.model = arrowModel;

            byte[] arrowTexData = readResource("arrow.png");
            if (arrowTexData != null) {
                ImageMeta meta = parseImageMeta(arrowTexData, "arrow.png");
                RawYsmModel.RawTexture rt = new RawYsmModel.RawTexture();
                rt.hash = sha256Hex(arrowTexData);
                rt.width = meta.width();
                rt.height = meta.height();
                rt.imageFormat = meta.format();
                rt.name = "arrow";
                rt.data = arrowTexData;
                rt.unknownFlag = 1;
                arrowSub.textures.put(rt.name, rt);
            }

            var file = parseAnimations("arrow.animation.json", getAnimTypeFromKey("arrow"));
            if (file != null) arrowSub.animationFiles.put("sub_anim", file);

            model.projectiles.add(arrowSub);
        }
    }

    public static boolean isModelFolder(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return false;
        }
        if (Files.isRegularFile(dir.resolve("ysm.json"))) {
            return true;
        }
        return Files.isRegularFile(dir.resolve("main.json")) && Files.isRegularFile(dir.resolve("arm.json"));
    }

    private void parseLegacyMetadata(JsonObject infoObj, boolean overwrite) {
        if (infoObj == null) return;
        if (infoObj.has("name") && (overwrite || model.metadata.name.isEmpty())) {
            model.metadata.name = getStr(infoObj, "name", "");
        }
        if (infoObj.has("tips") && (overwrite || model.metadata.tips.isEmpty())) {
            model.metadata.tips = getStr(infoObj, "tips", "");
        }
        if (infoObj.has("license") && (overwrite || model.metadata.licenseDescription.isEmpty())) {
            model.metadata.licenseDescription = getStr(infoObj, "license", "");
        }
        if (infoObj.has("free")) {
            if (overwrite || !model.properties.isFree) {
                model.properties.isFree = getBool(infoObj, "free", false);
            }
        }

        if (infoObj.has("authors") && infoObj.get("authors").isJsonArray()) {
            if (overwrite || model.metadata.authors.isEmpty()) {
                model.metadata.authors.clear();
                for (JsonElement e : infoObj.getAsJsonArray("authors")) {
                    RawYsmModel.RawMetadata.Author author = new RawYsmModel.RawMetadata.Author();
                    author.name = e.getAsString();
                    model.metadata.authors.add(author);
                }
            }
        }

        if (infoObj.has("extra_animation_names") && infoObj.get("extra_animation_names").isJsonArray()) {
            if (overwrite || model.properties.extraAnimations.isEmpty()) {
                model.properties.extraAnimations.clear();
                JsonArray extras = infoObj.getAsJsonArray("extra_animation_names");
                for (int i = 0; i < extras.size(); i++) {
                    String extraName = extras.get(i).getAsString();
                    model.properties.extraAnimations.put("extra" + i, extraName);
                }
            }
        }
    }
}
