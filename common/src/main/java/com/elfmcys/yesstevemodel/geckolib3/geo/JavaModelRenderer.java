

package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import com.elfmcys.yesstevemodel.compat.oculus.OculusCompat;

/** CPU bone transforms and vertex submission using the Java renderer. */
public class JavaModelRenderer {

    interface VertexSink {
        void vertex(float x, float y, float z, float u, float v, int light,
                float nx, float ny, float nz, boolean cullable);
    }

    /** Extract once while the animation is current; never retain a scratch lease in a render state. */
    public static PreparedModelMesh prepareMesh(PoseStack.Pose localPose, GeoModel model,
            float[] boneParams, float[] stateBuffer, int renderPartMask, int packedLight,
            int packedOverlay, float red, float green, float blue, float alpha) {
        if (model.bakedBones == null || model.bakedBones.isEmpty()) {
            return new PreparedModelMesh.Builder(packedOverlay, red, green, blue, alpha).build();
        }
        if (model.nativeGeometry != null && com.elfmcys.yesstevemodel.client.nativecpu.ModelCpuBackend.available()) {
            return RustMeshRenderer.prepare(localPose, model.nativeGeometry, boneParams, stateBuffer,
                    renderPartMask, packedLight, packedOverlay, red, green, blue, alpha);
        }
        long vertices = 0;
        for (GeoModel.BakedBone bone : model.bakedBones) {
            for (GeoModel.BakedCube cube : bone.cubes) vertices += cube.quads.size() * 4L;
        }
        MeshRenderScratch pooled = vertices <= Integer.MAX_VALUE
                ? MeshRenderScratch.acquire(model.bakedBones.size(), (int) vertices) : null;
        if (pooled != null) {
            try (pooled) {
                renderModelInto(pooled, localPose, null, true, model, boneParams, stateBuffer,
                        renderPartMask, packedLight, pooled);
                return pooled.freeze(packedOverlay, red, green, blue, alpha);
            }
        }

        PreparedModelMesh.Builder result = new PreparedModelMesh.Builder(packedOverlay, red, green, blue, alpha);
        MeshRenderScratch matrices = MeshRenderScratch.acquire(model.bakedBones.size(), 0);
        if (matrices == null) matrices = MeshRenderScratch.transientMatrices(model.bakedBones.size());
        try (MeshRenderScratch lease = matrices) {
            renderModelInto(result, localPose, null, true, model, boneParams, stateBuffer,
                    renderPartMask, packedLight, lease);
        }
        return result.build();
    }

    /** Native deferred submission: callbacks only read owned geometry, never a live model or pool. */
    public static void submitPreparedMesh(OrderedSubmitNodeCollector nodes, PoseStack worldPose,
            Matrix4fc projection, PreparedModelMesh mesh, RenderType type, boolean disableCulling,
            int outlineColor) {
        if (mesh.isEmpty()) return;
        PreparedModelMesh transformed = mesh.transformed(worldPose.last(), projection, disableCulling);
        if (transformed.isEmpty()) return;
        PoseStack identity = new PoseStack();
        Identifier texture = CustomEntityTranslucentRenderType.textureOf(type);
        if (texture != null && CustomEntityTranslucentRenderType.alphaPassesReady()) {
            nodes.submitCustomGeometry(identity, CustomEntityTranslucentRenderType.opaquePass(texture),
                    (pose, consumer) -> transformed.emit(consumer));
            nodes.submitCustomGeometry(identity, CustomEntityTranslucentRenderType.transparentPass(texture),
                    (pose, consumer) -> transformed.emit(consumer));
        } else {
            nodes.submitCustomGeometry(identity, type, (pose, consumer) -> {
                if (type.isOutline() && outlineColor != 0) transformed.emitOutline(consumer, outlineColor);
                else transformed.emit(consumer);
            });
        }
        // Unlike submitModel, custom geometry does not duplicate itself into the outline queue.
        if (outlineColor != 0 && !type.isOutline()) {
            type.outline().ifPresent(outline -> nodes.submitCustomGeometry(identity, outline,
                    (pose, consumer) -> transformed.emitOutline(consumer, outlineColor)));
        }
    }

    public static void renderMesh(VertexConsumer buffer, PoseStack.Pose pose, GeoModel model, float[] boneParams, float[] stateBuffer, int textureIndex, int renderPartMask, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        renderMesh(buffer, pose, model, boneParams, stateBuffer, textureIndex, renderPartMask, packedLight, packedOverlay, red, green, blue, alpha, null);
    }

    public static void renderMesh(VertexConsumer buffer, PoseStack.Pose pose, GeoModel model, float[] boneParams, float[] stateBuffer, int textureIndex, int renderPartMask, int packedLight, int packedOverlay, float red, float green, float blue, float alpha, Identifier textureLocation) {
        boolean isPreview = ModelPreviewRenderer.isPreview() || ModelPreviewRenderer.isExtraPlayer();
        renderModel(buffer, pose, null, false, model, boneParams,
                stateBuffer, textureIndex, renderPartMask, packedLight, packedOverlay,
                red, green, blue, alpha, isPreview);
    }

    /** Vertex collectors need every face, independently of the current projection. */
    public static void renderCapturedMesh(VertexConsumer buffer, PoseStack.Pose pose, GeoModel model,
            float[] boneParams, float[] stateBuffer, int textureIndex, int renderPartMask,
            int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        renderModel(buffer, pose, null, true, model, boneParams, stateBuffer,
                textureIndex, renderPartMask, packedLight, packedOverlay, red, green, blue, alpha,
                ModelPreviewRenderer.isPreview() || ModelPreviewRenderer.isExtraPlayer());
    }

    public static void renderModel(
            VertexConsumer vertexConsumer,
            PoseStack.Pose pose,
            Matrix4fc projectionMatrix,
            boolean isCompatMode,
            GeoModel mesh,
            float[] boneParams,
            float[] stateBuffer,
            int textureIndex, int renderPartMask,
            int packedLight, int packedOverlay,
            float r, float g, float b, float a,
            boolean isPreview) {

        if (mesh.bakedBones == null || mesh.bakedBones.isEmpty()) return;
        MeshRenderScratch scratch = MeshRenderScratch.acquire(mesh.bakedBones.size(), 0);
        if (scratch == null) scratch = MeshRenderScratch.transientMatrices(mesh.bakedBones.size());
        try (MeshRenderScratch lease = scratch) {
            VertexSink sink = (x, y, z, u, v, light, nx, ny, nz, cullable) -> vertexConsumer
                    .addVertex(x, y, z).setColor(r, g, b, a).setUv(u, v)
                    .setOverlay(packedOverlay).setLight(light).setNormal(nx, ny, nz);
            renderModelInto(sink, pose, projectionMatrix,
                    isCompatMode || (!isPreview && OculusCompat.isRenderingShadowPass()), mesh,
                    boneParams, stateBuffer, renderPartMask, packedLight, lease);
        }
    }

    private static void renderModelInto(VertexSink sink, PoseStack.Pose pose, Matrix4fc projection,
            boolean disableCulling, GeoModel mesh, float[] boneParams, float[] stateBuffer,
            int renderPartMask, int packedLight, MeshRenderScratch scratch) {
        Matrix4f rootPoseMat = pose.pose();
        Matrix3f rootNormalMC = pose.normal();

        Matrix4f identityMat = scratch.identity;
        Matrix4f globalBoneMat = scratch.globalBone;
        Matrix4f projBoneMat = scratch.projectedBone;
        Matrix3f localNormalMat = scratch.localNormal;
        Matrix3f globalNormalMat = scratch.globalNormal;

        Vector4f p1 = scratch.p1;
        Vector4f p2 = scratch.p2;
        Vector4f p3 = scratch.p3;
        Vector4f tempPos = scratch.position;
        Vector3f tempNorm = scratch.normal;
        Matrix4f[] boneLocalTransforms = scratch.matrices;
        boolean[] boneVisible = scratch.visible;
        boolean[] childrenVisible = scratch.childrenVisible;

        for (int i = 0; i < mesh.bakedBones.size(); i++) {
            calculateBoneMatrix(i, mesh.bakedBones, boneParams, boneLocalTransforms, boneVisible,
                    childrenVisible, identityMat, stateBuffer, scratch.calculated);
        }

        for (int i = 0; i < mesh.bakedBones.size(); i++) {
            if (!boneVisible[i]) {
                continue;
            }

            GeoModel.BakedBone bone = mesh.bakedBones.get(i);
            if (renderPartMask != 0 && bone.partMask != renderPartMask && bone.partMask != 3) {
                continue;
            }

            Matrix4f localBoneMat = boneLocalTransforms[i];
            globalBoneMat.set(rootPoseMat).mul(localBoneMat);
            if (projection != null) projBoneMat.set(projection).mul(globalBoneMat);

            // 法線全域矩陣
            localBoneMat.normal(localNormalMat);
            globalNormalMat.set(rootNormalMC).mul(localNormalMat);

            int currentPackedLight = bone.glow ? LightCoordsUtil.FULL_BRIGHT : packedLight;

            for (GeoModel.BakedCube cube : bone.cubes) {
                for (GeoModel.BakedQuad quad : cube.quads) {
                    if (cube.cullable && !disableCulling && projection != null) {
                        p1.set(quad.positions[0], quad.positions[1], quad.positions[2], 1.0f).mul(projBoneMat);
                        p2.set(quad.positions[3], quad.positions[4], quad.positions[5], 1.0f).mul(projBoneMat);
                        p3.set(quad.positions[6], quad.positions[7], quad.positions[8], 1.0f).mul(projBoneMat);
                        float det = p1.x() * (p2.y() * p3.w() - p3.y() * p2.w()) - p2.x() * (p1.y() * p3.w() - p3.y() * p1.w()) + p3.x() * (p1.y() * p2.w() - p2.y() * p1.w());
                        if (det <= 0.0f) {
                            continue;
                        }
                    }
                    tempNorm.set(quad.normal[0], quad.normal[1], quad.normal[2]).mul(globalNormalMat).normalize();
                    for (int v = 0; v < 4; v++) {
                        int positionOffset = v * 3;
                        int uvOffset = v * 2;
                        tempPos.set(quad.positions[positionOffset], quad.positions[positionOffset + 1], quad.positions[positionOffset + 2], 1.0f).mul(globalBoneMat);
                        sink.vertex(tempPos.x(), tempPos.y(), tempPos.z(), quad.uvs[uvOffset],
                                quad.uvs[uvOffset + 1], currentPackedLight, tempNorm.x(), tempNorm.y(),
                                tempNorm.z(), cube.cullable);
                    }
                }
            }
        }
    }

    /** Public transform/visibility helper retained for consumers of the Java model API. */
    public static Matrix4f calculateBoneMatrix(int idx, java.util.List<GeoModel.BakedBone> bones, float[] boneParams, Matrix4f[] cache, boolean[] visibleCache, boolean[] childrenVisibleCache, Matrix4f rootPose, float[] stateBuffer) {
        return calculateBoneMatrix(idx, bones, boneParams, cache, visibleCache, childrenVisibleCache,
                rootPose, stateBuffer, null);
    }

    private static Matrix4f calculateBoneMatrix(int idx, java.util.List<GeoModel.BakedBone> bones,
            float[] boneParams, Matrix4f[] cache, boolean[] visibleCache, boolean[] childrenVisibleCache,
            Matrix4f rootPose, float[] stateBuffer, boolean[] calculated) {
        if (calculated == null ? cache[idx] != null : calculated[idx]) return cache[idx];

        GeoModel.BakedBone bone = bones.get(idx);
        Matrix4f parentMatrix = rootPose;
        boolean ancestorsVisible = true;

        if (bone.parentIdx != -1) {
            parentMatrix = calculateBoneMatrix(bone.parentIdx, bones, boneParams, cache, visibleCache,
                    childrenVisibleCache, rootPose, stateBuffer, calculated);
            ancestorsVisible = childrenVisibleCache[bone.parentIdx];
        }

        Matrix4f localMat = calculated == null ? new Matrix4f(parentMatrix) : cache[idx].set(parentMatrix);

        int pOffset = idx * 12;
        float animRx = boneParams[pOffset];
        float animRy = boneParams[pOffset + 1];
        float animRz = boneParams[pOffset + 2];
        float animTx = boneParams[pOffset + 3];
        float animTy = boneParams[pOffset + 4];
        float animTz = boneParams[pOffset + 5];
        float animSx = boneParams[pOffset + 6];
        float animSy = boneParams[pOffset + 7];
        float animSz = boneParams[pOffset + 8];

        boolean selfHidden = boneParams[pOffset + 9] != 0.0f;
        boolean hideChildren = boneParams[pOffset + 10] != 0.0f;
        boolean trackTransform = boneParams[pOffset + 11] != 0.0f;
        boolean collapsed = animSx == 0.0f && animSy == 0.0f && animSz == 0.0f;
        boolean isVisible = ancestorsVisible && !selfHidden && !collapsed;
        childrenVisibleCache[idx] = ancestorsVisible && !hideChildren && !collapsed;

        localMat.translate(
                (bone.pivotX - animTx) * 0.0625f,
                (bone.pivotY + animTy) * 0.0625f,
                (bone.pivotZ + animTz) * 0.0625f
        );
        localMat.rotateZ(animRz);
        localMat.rotateY(animRy);
        localMat.rotateX(animRx);

        if (animSx != 1.0f || animSy != 1.0f || animSz != 1.0f) {
            localMat.scale(animSx, animSy, animSz);
        }

        if (trackTransform && stateBuffer != null && isVisible) {
            int offset = idx * 4;
            // bone pivot abs
            if (offset + 2 < stateBuffer.length) {
                stateBuffer[offset + 0] =-localMat.m30() * 16;
                stateBuffer[offset + 1] = localMat.m31() * 16;
                stateBuffer[offset + 2] = localMat.m32() * 16;
            }
        }

        localMat.translate(-bone.pivotX / 16f, -bone.pivotY / 16f, -bone.pivotZ / 16f);

        cache[idx] = localMat;
        if (calculated != null) calculated[idx] = true;
        visibleCache[idx] = isVisible; // 保存當前骨骼的可見性
        return localMat;
    }

}
