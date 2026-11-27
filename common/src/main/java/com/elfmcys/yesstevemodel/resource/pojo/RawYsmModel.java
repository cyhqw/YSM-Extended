package com.elfmcys.yesstevemodel.resource.pojo;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class RawYsmModel {
    public transient boolean javaCpuOnly;
    public transient com.elfmcys.yesstevemodel.resource.PreprocessedModel preprocessed;
    public String modelId;
    public int formatVersion;
    public RawMetadata metadata = new RawMetadata();
    public RawProperties properties = new RawProperties();
    public RawMainEntity mainEntity = new RawMainEntity();
    public List<RawSubEntity> vehicles = new ArrayList<>();
    public List<RawSubEntity> projectiles = new ArrayList<>();
    public Map<String, RawDataFile> soundFiles = new LinkedHashMap<>();
    public Map<String, RawTextFile> functionFiles = new LinkedHashMap<>();
    public Map<String, RawLanguageFile> languageFiles = new LinkedHashMap<>(); // locale -> key/value
    public RawFooter footer = new RawFooter();

    public static class RawMainEntity {
        public RawGeometry mainModel;
        public RawGeometry armModel;
        public Map<String, RawTexture> textures = new LinkedHashMap<>();
        public Map<String, RawAnimationFile> animationFiles = new LinkedHashMap<>();
        public List<RawAnimationControllerFile> animationControllerFiles = new ArrayList<>();
    }

    public static class RawAnimationControllerFile {
        public String name;
        public String hash;
        public int legacyUnknownInt;
        public Map<String, RawAnimationController> controllers = new LinkedHashMap<>();
    }

    public static class RawSubEntity {
        public String[] matchIds;
        public RawGeometry model;
        public Map<String, RawTexture> textures = new LinkedHashMap<>();
        public Map<String, RawAnimationFile> animationFiles = new LinkedHashMap<>();
        public List<RawAnimationControllerFile> animationControllerFiles = new ArrayList<>();
    }

    public static class RawGeometry {
        public transient String legacyMetadata;
        public transient int[] parentIndices;
        public transient int[] partMasks;
        public transient int[] calculationOrder;
        public transient int[] boneCubeCounts;
        public transient int[] cubeFaceCounts;
        public int modelType; // 1=main, 2=arm, 3=arrow
        public String identifier = "";
        public String sha256 = "";
        public float textureWidth = 64f;
        public float textureHeight = 64f;
        public float visibleBoundsWidth;
        public float visibleBoundsHeight;
        public float[] visibleBoundsOffset;
        public float unkFloat1, unkFloat2;

        // 這三個值在解析後直接讀取但未使用，且通常為0。
        // 作用暫時不明確
        public int footerPad1, footerPad2, footerPad3;

        public List<RawBone> bones = new ArrayList<>();
    }

    public static class RawBone {
        public String name;
        public String parentName;
        public float[] pivot = new float[3];
        public float[] rotation = new float[3];
        public int unkPad1, unkPad2, unkPad3, unkPad4, unkPad5;
        public List<RawCube> cubes = new ArrayList<>();
    }

    public static class RawCube {
        /** Continuous normal + four xyz/uv vertices (23 floats per face), supplied by preprocessing. */
        public transient float[] packedFaces;
        public int faceCount() { return packedFaces == null ? faces.size() : packedFaces.length / 23; }
        public void materializeFaces() {
            if (packedFaces == null) return;
            for (int offset = 0; offset < packedFaces.length; offset += 23) {
                RawFace face = new RawFace(); System.arraycopy(packedFaces, offset, face.normal, 0, 3);
                for (int v = 0; v < 4; v++) {
                    System.arraycopy(packedFaces, offset + 3 + v * 5, face.positions[v], 0, 3);
                    face.u[v] = packedFaces[offset + 6 + v * 5]; face.v[v] = packedFaces[offset + 7 + v * 5];
                }
                faces.add(face);
            }
            packedFaces = null;
        }
        public List<RawFace> faces = new ArrayList<>();
        // 作用暫時不明確，且通常為0
        public int unkInt1, unkInt2, unkInt3;
    }

    public static class RawFace {
        public float[] normal = new float[3];
        public float[][] positions = new float[4][3]; //4 個頂點的 xyz 座標
        public float[] u = new float[4];
        public float[] v = new float[4];
    }

    public static class RawAnimationFile {
        public transient com.elfmcys.yesstevemodel.resource.PreprocessedAnimation preprocessed;
        private transient java.util.function.Supplier<RawAnimationFile> rawSource;
        public transient boolean rawFramesPending;

        /** Runtime tables omit keyframes that their prepared intervals already represent. */
        public synchronized void deferRaw(java.util.function.Supplier<RawAnimationFile> source) {
            rawSource = Objects.requireNonNull(source);
            rawFramesPending = true;
        }

        /** Java fallback and serializers restore original keyframes only when needed. */
        public synchronized void ensureRaw() {
            if (!rawFramesPending) return;
            if (rawSource == null) throw new IllegalStateException("Runtime animation has no source keyframes");
            RawAnimationFile source = Objects.requireNonNull(rawSource.get());
            animations = source.animations;
            rawSource = null;
            rawFramesPending = false;
        }
        // 1 - main -> animation-main
        // 2 - arm -> animation-arm
        // 3 - extra -> animation-extra
        // 4 - tac -> animation-tac
        // 5 - arrow -> animation-arrow
        // 6 - carryon -> animation-carryon
        // 7 - parcool -> animation-parcool
        // 8 - swem -> animation-swem
        // 9 - slashblade -> animation-slashblade
        // 10 - tlm -> animation-tlm
        // 11 - fp_arm -> animation-fp_arm
        // 12 - immersive_melodies -> animation-immersive_melodies
        // 13 - irons_spell_books -> animation-irons_spell_books
        public int animType;
        public String fileHash;
        public Map<String, RawAnimation> animations = new LinkedHashMap<>();
    }

    public static class RawAnimation {
        public String name;
        public float length;
        public int loopMode;
        // Float or String
        public Object blendWeight;

        // 作用暫時不明確，且通常為0
        public int unkInt1, unkInt2, unkInt4;

        public List<RawBoneAnimation> boneAnimations = new ArrayList<>();
        public List<RawTimelineEvent> timelineEvents = new ArrayList<>();
        public List<RawSoundEffect> soundEffects = new ArrayList<>();
    }

    public static class RawBoneAnimation {
        public String boneName;
        public List<RawKeyframe> rotation = new ArrayList<>();
        public List<RawKeyframe> position = new ArrayList<>();
        public List<RawKeyframe> scale = new ArrayList<>();
    }

    public static class RawKeyframe {
        public float timestamp;
        public int interpolationMode; // 0: linear, 1: catmullrom
        public Object[] postData;
        public Object[] preData;
        public transient RawMolangVector postVector;
        public transient RawMolangVector preVector;
        public boolean hasPreData;

        public RawKeyframe() {
            postData = new Object[3];
            preData = new Object[3];
        }

        /** Takes the vectors already decoded by a reader without allocating replacements. */
        public RawKeyframe(float timestamp, int interpolationMode, Object[] preData, Object[] postData,
                           boolean hasPreData) {
            this.timestamp = timestamp;
            this.interpolationMode = interpolationMode;
            this.preData = preData;
            this.postData = postData;
            this.hasPreData = hasPreData;
        }

        /** Folder values stay typed until a client build or a binary export consumes them. */
        public RawKeyframe(float timestamp, int interpolationMode, RawMolangVector preVector,
                           RawMolangVector postVector, boolean hasPreData) {
            this.timestamp = timestamp;
            this.interpolationMode = interpolationMode;
            this.preVector = preVector;
            this.postVector = postVector;
            this.hasPreData = hasPreData;
        }

        public Object rawValue(int axis, boolean pre) {
            RawMolangVector vector = pre ? preVector : postVector;
            return vector == null ? (pre ? preData : postData)[axis] : vector.rawValue(axis);
        }
    }

    /** Unboxed folder constants and original expressions; compilation belongs to the client model scope. */
    public record RawMolangVector(float x, float y, float z, String xExpression, String yExpression,
                                  String zExpression) {
        public static final RawMolangVector ZERO = new RawMolangVector(0, 0, 0, null, null, null);

        public float constant(int axis) {
            return switch (axis) { case 0 -> x; case 1 -> y; case 2 -> z; default -> throw new IndexOutOfBoundsException(axis); };
        }

        public String expression(int axis) {
            return switch (axis) { case 0 -> xExpression; case 1 -> yExpression; case 2 -> zExpression; default -> throw new IndexOutOfBoundsException(axis); };
        }

        public Object rawValue(int axis) {
            String expression = expression(axis);
            return expression == null ? constant(axis) : expression;
        }
    }

    public static class RawTimelineEvent {
        public float timestamp;
        public List<String> events = new ArrayList<>();
    }

    public static class RawSoundEffect {
        public String effectName;
        public float timestamp;
    }

    public static class RawTexture {
        public String name;
        public String hash;
        public int width;
        public int height;
        public int imageFormat;
        public byte[] data;

        /**
         * 缺省值為1（表示正常紋理）
         * 在舊格式模型（≤15）中常出現0
         * 現代格式（≥26）幾乎全為1
         */
        public int unknownFlag;
        public List<SubTexture> subTextures = new ArrayList<>();

        public static class SubTexture {
            public String hash;
            // 1=法線貼圖，2=高光貼圖
            public int specularType;
            public int width;
            public int height;

            // 子紋理圖像格式
            public int imageFormat;
            public byte[] data;

            // 作用暫時不明確，且通常為1
            public int unknownFlag;
        }
    }

    public static class RawAnimationController {
        public String animationName;
        public String initialState;

        public List<RawControllerState> states = new ArrayList<>();
    }

    public static class RawControllerState {
        public String name;
        public List<Map.Entry<String, String>> animations = new ArrayList<>();
        public List<Map.Entry<String, String>> transitions = new ArrayList<>();
        public List<String> onEntry = new ArrayList<>();
        public List<String> onExit = new ArrayList<>();
        public List<String> soundEffects = new ArrayList<>();
        public float blendTransitionValue;
        public boolean blendViaShortestPath;
        public Map<Float, Float> blendTransitions = new LinkedHashMap<>();
    }

    public static class RawMetadata {
        public String name = "";
        public String tips = "";
        public String licenseType = "";
        public String licenseDescription = "";
        public List<Author> authors = new ArrayList<>();
        public Map<String, String> links = new LinkedHashMap<>();
        public List<RawImage> extraAvatars = new ArrayList<>();

        public static class Author {
            public String name = "";
            public String role = "";
            public String comment = "";
            public Map<String, String> contacts = new LinkedHashMap<>();
            public String avatar = "";
            public RawImage avatarImage = null;
        }
    }

    public static class RawImage {
        public String name;
        public byte[] data;
        public int width;
        public int height;
        public int format;

        // 作用暫時不明確，且通常為1
        public int unknownFlag;
    }

    public static class RawProperties {
        public String sha256 = "";
        public float widthScale = 0.7f;
        public float heightScale = 0.7f;
        public String defaultTexture = "default";
        public String previewAnimation = "";

        public boolean isFree = false;
        public boolean renderLayersFirst = false;
        public boolean allCutout = false;
        public boolean disablePreviewRotation = false;
        public boolean guiNoLighting = false;
        public boolean mergeMultilineExpr = false; // TODO:什么时候默认为true

        public String guiForeground = "";
        public String guiBackground = "";

        public List<RawImage> backgroundImages = new ArrayList<>();

        public Map<String, String> extraAnimations = new LinkedHashMap<>();
        public List<ExtraAnimationClassify> extraAnimationClassifies = new ArrayList<>();
        public List<ExtraAnimationButton> extraAnimationButtons = new ArrayList<>();
    }

    public static class ExtraAnimationClassify {
        public String id;
        public Map<String, String> extras = new LinkedHashMap<>();
    }

    public static class ExtraAnimationButton {
        public String id;
        public String name;
        public String description;
        public List<ConfigForm> forms = new ArrayList<>();
    }

    public static class ConfigForm {
        public String type; // checkbox, radio, range
        public String title;
        public String description;
        public String defaultValue;
        public float step, min, max;
        public Map<String, String> labels = new LinkedHashMap<>();
    }


    public static class RawDataFile {
        public String hash = "";
        public byte[] data;
        public RawDataFile() {}
        public RawDataFile(String hash, byte[] data) {
            this.hash = hash;
            this.data = data;
        }
    }

    /** Valid UTF-8 needs only text; malformed input also retains its exact export bytes. */
    public static class RawTextFile {
        public String hash = "";
        private String text = "";
        private transient byte[] originalBytes;

        public RawTextFile() {}

        public RawTextFile(String hash, byte[] data) {
            this.hash = hash;
            try {
                text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
            } catch (CharacterCodingException malformedUtf8) {
                text = new String(data, StandardCharsets.UTF_8);
                originalBytes = data;
            }
        }

        public String text() { return text; }

        public byte[] bytes() {
            return originalBytes == null ? text.getBytes(StandardCharsets.UTF_8) : originalBytes;
        }
    }

    public static class RawLanguageFile {
        public String hash = "";
        public Map<String, String> data = new LinkedHashMap<>();
        public RawLanguageFile() {}
        public RawLanguageFile(String hash, Map<String, String> data) {
            this.hash = hash;
            this.data = data;
        }
    }

    public static class RawFooter {
        public int version = 65535;
        public int unkInt1 = 1;// 通常为1
        public String rand = "";
        public long time = 0;
        public String extra = "";
        public int unkInt2 = 0; // format >= 24
    }
}
