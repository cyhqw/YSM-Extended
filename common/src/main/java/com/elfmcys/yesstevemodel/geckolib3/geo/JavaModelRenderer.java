

package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import com.elfmcys.yesstevemodel.compat.oculus.OculusCompat;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCompat;

/** CPU bone transforms and vertex submission using the Java renderer. */
public class JavaModelRenderer {

    /** Model rendering with Iris-managed shaders or the original fragment-level alpha passes. */
    public static void renderMeshWithAlphaPasses(MultiBufferSource buffers, PoseStack.Pose pose, GeoModel model,
            float[] boneParams, float[] stateBuffer, int textureIndex, int renderPartMask,
            int packedLight, int packedOverlay, float red, float green, float blue, float alpha,
            ResourceLocation texture) {
        if (RealCameraCompat.isVertexCapture(buffers)) {
            // Capture one complete mesh; Real Camera owns subsequent clipping and submission.
            renderCapturedMesh(buffers.getBuffer(RenderType.entityTranslucent(texture)), pose, model,
                    boneParams, stateBuffer, textureIndex, renderPartMask, packedLight, packedOverlay,
                    red, green, blue, alpha);
            return;
        }
        if (!ModelPreviewRenderer.isPreview() && !ModelPreviewRenderer.isExtraPlayer()
                && OculusCompat.isShaderPackInUse()) {
            // Keep vanilla shader states so Iris selects its hand/world programs, but retain
            // model submission order: centroid sorting can move intersecting translucent
            // faces ahead of opaque geometry and hide it through depth writes.
            // Iris also defers hand batches, so let the supplied buffer source own the flush.
            renderMesh(buffers.getBuffer(CustomEntityTranslucentRenderType.get(texture)), pose, model,
                    boneParams, stateBuffer, textureIndex, renderPartMask, packedLight, packedOverlay,
                    red, green, blue, alpha, texture);
            return;
        }
        if (!(buffers instanceof MultiBufferSource.BufferSource immediate)
                || !CustomEntityTranslucentRenderType.alphaPassesReady()) {
            // Outline and other wrapped consumers must retain their existing geometry routing.
            renderMesh(buffers.getBuffer(CustomEntityTranslucentRenderType.get(texture)), pose, model,
                    boneParams, stateBuffer, textureIndex, renderPartMask, packedLight, packedOverlay,
                    red, green, blue, alpha, texture);
            return;
        }
        MeshRenderScratch prepared = prepareMesh(pose, model, boneParams, stateBuffer, renderPartMask,
                packedLight, packedOverlay, red, green, blue, alpha);
        if (prepared != null) {
            try (prepared) {
                RenderType opaque = CustomEntityTranslucentRenderType.opaquePass(texture);
                prepared.emit(immediate.getBuffer(opaque), packedOverlay, red, green, blue, alpha);
                immediate.endBatch(opaque);
                RenderType transparent = CustomEntityTranslucentRenderType.transparentPass(texture);
                prepared.emit(immediate.getBuffer(transparent), packedOverlay, red, green, blue, alpha);
                immediate.endBatch(transparent);
            }
            return;
        }
        RenderType opaque = CustomEntityTranslucentRenderType.opaquePass(texture);
        renderMesh(immediate.getBuffer(opaque), pose, model, boneParams, stateBuffer, textureIndex,
                renderPartMask, packedLight, packedOverlay, red, green, blue, alpha, texture);
        immediate.endBatch(opaque);

        RenderType transparent = CustomEntityTranslucentRenderType.transparentPass(texture);
        renderMesh(immediate.getBuffer(transparent), pose, model, boneParams, stateBuffer, textureIndex,
                renderPartMask, packedLight, packedOverlay, red, green, blue, alpha, texture);
        immediate.endBatch(transparent);
    }

    public static void renderMesh(VertexConsumer buffer, PoseStack.Pose pose, GeoModel model, float[] boneParams, float[] stateBuffer, int textureIndex, int renderPartMask, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        renderMesh(buffer, pose, model, boneParams, stateBuffer, textureIndex, renderPartMask, packedLight, packedOverlay, red, green, blue, alpha, null);
    }

    public static void renderMesh(VertexConsumer buffer, PoseStack.Pose pose, GeoModel model, float[] boneParams, float[] stateBuffer, int textureIndex, int renderPartMask, int packedLight, int packedOverlay, float red, float green, float blue, float alpha, net.minecraft.resources.ResourceLocation textureLocation) {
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
            Matrix4f projectionModelViewMatrix,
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
            renderModelInto(vertexConsumer, pose, isCompatMode, mesh, boneParams, stateBuffer,
                    renderPartMask, packedLight, packedOverlay, r, g, b, a, isPreview, lease);
        }
    }

    private static MeshRenderScratch prepareMesh(PoseStack.Pose pose, GeoModel mesh,
            float[] boneParams, float[] stateBuffer, int renderPartMask, int light, int overlay,
            float r, float g, float b, float a) {
        if (mesh.bakedBones == null || mesh.bakedBones.isEmpty()) return null;
        long vertices = 0;
        for (GeoModel.BakedBone bone : mesh.bakedBones) {
            for (GeoModel.BakedCube cube : bone.cubes) {
                vertices += cube.quads.size() * 4L;
                if (vertices > MeshRenderScratch.MAX_BYTES / 36) return null;
            }
        }
        MeshRenderScratch scratch = MeshRenderScratch.acquire(mesh.bakedBones.size(), (int) vertices);
        if (scratch == null) return null;
        try {
            renderModelInto(null, pose, false, mesh, boneParams, stateBuffer, renderPartMask, light,
                    overlay, r, g, b, a, ModelPreviewRenderer.isPreview() || ModelPreviewRenderer.isExtraPlayer(), scratch);
            return scratch;
        } catch (RuntimeException | Error failure) {
            scratch.close();
            throw failure;
        }
    }

    private static void renderModelInto(VertexConsumer vertexConsumer, PoseStack.Pose pose,
            boolean isCompatMode, GeoModel mesh, float[] boneParams, float[] stateBuffer,
            int renderPartMask, int packedLight, int packedOverlay, float r, float g, float b, float a,
            boolean isPreview, MeshRenderScratch scratch) {
        boolean shadowPass = !isPreview && OculusCompat.isRenderingShadowPass();

        Matrix4f rootPoseMat = pose.pose();
        Matrix3f rootNormalMC = pose.normal();
        Matrix4f projMat = RenderSystem.getProjectionMatrix();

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
            projBoneMat.set(projMat).mul(globalBoneMat);

            // 法線全域矩陣
            localBoneMat.normal(localNormalMat);
            globalNormalMat.set(rootNormalMC).mul(localNormalMat);

            int currentPackedLight = bone.glow ? LightTexture.pack(15, 15) : packedLight;

            for (GeoModel.BakedCube cube : bone.cubes) {
                for (GeoModel.BakedQuad quad : cube.quads) {
                    if (cube.cullable && !shadowPass && !isCompatMode) {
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
                        if (vertexConsumer == null) {
                            scratch.vertex(tempPos.x(), tempPos.y(), tempPos.z(), quad.uvs[uvOffset],
                                    quad.uvs[uvOffset + 1], currentPackedLight, tempNorm.x(), tempNorm.y(), tempNorm.z());
                        } else {
                            vertexConsumer.addVertex(tempPos.x(), tempPos.y(), tempPos.z()).setColor(r, g, b, a).setUv(quad.uvs[uvOffset], quad.uvs[uvOffset + 1]).setOverlay(packedOverlay).setLight(currentPackedLight).setNormal(tempNorm.x(), tempNorm.y(), tempNorm.z());
                        }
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
