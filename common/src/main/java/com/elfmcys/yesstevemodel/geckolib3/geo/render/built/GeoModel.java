package com.elfmcys.yesstevemodel.geckolib3.geo.render.built;

import com.elfmcys.yesstevemodel.client.texture.TextureAlpha;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.geo.BakedGeometry;
import com.elfmcys.yesstevemodel.resource.models.GeometryDescription;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntLists;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Bedrock的.geo模型文件
 */
public class GeoModel {

    @NotNull
    public final List<GeoBone> bones;
    public final BoneIndex boneIndex;

    @NotNull
    public final IntList leftHandIds;

    @NotNull
    public final IntList rightHandIds;

    @NotNull
    public final IntList elytraIds;

    @NotNull
    public final IntList tacPistolIds;

    @NotNull
    public final IntList tacRifleIds;

    @NotNull
    public final IntList leftWaistIds;

    @NotNull
    public final IntList rightWaistIds;

    @NotNull
    public final IntList leftShoulderIds;

    @NotNull
    public final IntList rightShoulderIds;

    @NotNull
    public final IntList bladeIds;

    @NotNull
    public final IntList sheathIds;

    @NotNull
    public final IntList headIds;

    @NotNull
    public final IntList backpackIds;

    public final boolean hasCustomLeftHand;

    public final boolean hasCustomRightHand;

    public final boolean hasCustomLimbs;

    @NotNull
    private final GeometryDescription properties;

    private boolean[] translucentTexture;
    private byte[] faceAlphaPasses = new byte[0];
    private int alphaTextureCount;
    private volatile BakedMesh bakedMesh;

    @NotNull
    public final List<IntList> extraLeftHandGroups = new ObjectArrayList<>();

    @NotNull
    public final List<IntList> extraRightHandGroups = new ObjectArrayList<>();

    @NotNull
    public final List<IntList> passengerGroups = new ObjectArrayList<>();

    public List<BakedBone> bakedBones;

    public static class BakedBone {
        public String name;
        public boolean glow;
        public int parentIdx = -1;
        public float pivotX, pivotY, pivotZ;
        public float rotX, rotY, rotZ;
        public BakedGeometry geometry = BakedGeometry.EMPTY;
        public int partMask;
    }

    public long bakedGeometryBytes() {
        long bytes = (long) faceAlphaPasses.length + translucentTexture.length;
        if (bakedBones != null) {
            for (var bone : bakedBones) bytes += bone.geometry.estimatedBytes();
        }
        return bytes;
    }

    /** @deprecated Render dispatchers own and retire GPU buffers. */
    @Deprecated
    public void freeNativeCache() {
    }

    public GeoModel(GeoBone[] geoBones, String[][] strArr, boolean[] zArr, @NotNull GeometryDescription properties, boolean[] zArr2) {
        this.bones = ObjectLists.unmodifiable(ObjectArrayList.wrap(geoBones));
        this.boneIndex = new BoneIndex(this.bones);
        this.leftHandIds = resolveBoneIds(strArr[0]);
        this.rightHandIds = resolveBoneIds(strArr[1]);
        this.elytraIds = resolveBoneIds(strArr[2]);
        this.tacPistolIds = resolveBoneIds(strArr[3]);
        this.tacRifleIds = resolveBoneIds(strArr[4]);
        this.leftWaistIds = resolveBoneIds(strArr[5]);
        this.rightWaistIds = resolveBoneIds(strArr[6]);
        this.leftShoulderIds = resolveBoneIds(strArr[7]);
        this.rightShoulderIds = resolveBoneIds(strArr[8]);
        this.bladeIds = resolveBoneIds(strArr[9]);
        this.sheathIds = resolveBoneIds(strArr[10]);
        this.headIds = resolveBoneIds(strArr[11]);
        this.backpackIds = resolveBoneIds(strArr[12]);
        for (int i = 13; i <= 19; i++) {
            String[] strArr2 = strArr[i];
            if (strArr2.length > 0) {
                this.extraLeftHandGroups.add(resolveBoneIds(strArr2));
            }
        }
        for (int i = 20; i <= 26; i++) {
            String[] strArr3 = strArr[i];
            if (strArr3.length > 0) {
                this.extraRightHandGroups.add(resolveBoneIds(strArr3));
            }
        }
        for (int i = 27; i <= 34; i++) {
            String[] strArr4 = strArr[i];
            if (strArr4.length > 0) {
                this.passengerGroups.add(resolveBoneIds(strArr4));
            }
        }
        this.hasCustomLeftHand = zArr[0]; // has left hand?
        this.hasCustomRightHand = zArr[1]; // has right hand?
        this.hasCustomLimbs = zArr[2]; // has background
        this.translucentTexture = zArr2;
        this.properties = properties;
    }

    private static IntList resolveBoneIds(String[] strArr) {
        IntArrayList intArrayList = new IntArrayList(strArr.length);
        for (String str : strArr) {
            intArrayList.add(StringPool.computeIfAbsent(str));
        }
        return IntLists.unmodifiable(intArrayList);
    }

    @NotNull
    public List<GeoBone> topLevelBones() {
        return this.bones;
    }

    public GeometryDescription getProperties() {
        return this.properties;
    }

    public boolean isTranslucentTexture(int i) {
        if (i < 0 || i >= this.translucentTexture.length) {
            return false;
        }
        return this.translucentTexture[i];
    }

    public void setFaceAlphaPasses(byte[] passes, int textureCount) {
        this.faceAlphaPasses = passes;
        this.alphaTextureCount = textureCount;
        this.bakedMesh = null;
    }

    public int alphaPasses(int offset, int textureIndex) {
        return alphaPasses(faceAlphaPasses, alphaTextureCount, offset, textureIndex);
    }

    private static int alphaPasses(byte[] passes, int count, int offset, int textureIndex) {
        if (offset < 0 || textureIndex < 0 || textureIndex >= count) return TextureAlpha.BOTH_PASSES;
        return TextureAlpha.getPasses(passes, offset + textureIndex);
    }

    /** Deferred draws may retain baked geometry, never the mutable animation bones. */
    public BakedMesh bakedMesh() {
        BakedMesh result = bakedMesh;
        if (result == null) {
            result = new BakedMesh(this);
            bakedMesh = result;
        }
        return result;
    }

    public static final class BakedMesh {
        public final List<BakedGeometry> bones;
        private final byte[] passes;
        private final int textureCount;

        private BakedMesh(GeoModel model) {
            bones = model.bakedBones.stream().map(bone -> bone.geometry).toList();
            passes = model.faceAlphaPasses;
            textureCount = model.alphaTextureCount;
        }

        public boolean hasAlphaPasses(int textureIndex) {
            return textureIndex >= 0 && textureIndex < textureCount && passes.length != 0;
        }

        public int alphaPasses(int offset, int textureIndex) {
            return GeoModel.alphaPasses(passes, textureCount, offset, textureIndex);
        }
    }

    public void setTranslucentTexture(int i, boolean translucent) {
        ensureTranslucentTextureCapacity(i);
        this.translucentTexture[i] = translucent;
    }

    private void ensureTranslucentTextureCapacity(int maxIndex) {
        if (maxIndex >= this.translucentTexture.length) {
            boolean[] expanded = new boolean[maxIndex + 1];
            System.arraycopy(this.translucentTexture, 0, expanded, 0, this.translucentTexture.length);
            this.translucentTexture = expanded;
        }
    }
}
