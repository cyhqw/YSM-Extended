

package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.client.texture.TextureAlpha;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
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

import java.util.function.IntFunction;

/** CPU bone transforms and vertex submission using the Java renderer. */
public class JavaModelRenderer {

    interface VertexSink {
        void vertex(float x, float y, float z, float u, float v, int light,
                float nx, float ny, float nz, int quadFlags);
    }

    /** Extract once while the animation is current; never retain a scratch lease in a render state. */
    public static PreparedModelMesh prepareMesh(PoseStack.Pose localPose, GeoModel model,
            float[] boneParams, float[] stateBuffer, int renderPartMask, int packedLight,
            int packedOverlay, float red, float green, float blue, float alpha) {
        return prepareMesh(localPose, model, boneParams, stateBuffer, renderPartMask, packedLight,
                packedOverlay, red, green, blue, alpha, -1);
    }

    static PreparedModelMesh prepareMesh(PoseStack.Pose localPose, GeoModel model,
            float[] boneParams, float[] stateBuffer, int renderPartMask, int packedLight,
            int packedOverlay, float red, float green, float blue, float alpha, int textureIndex) {
        if (model.bakedBones == null || model.bakedBones.isEmpty()) {
            return new PreparedModelMesh.Builder(0, packedOverlay, red, green, blue, alpha).build();
        }
        PreparedModelMesh.Builder result = new PreparedModelMesh.Builder(packedOverlay, red, green, blue, alpha);
        try (MeshRenderScratch lease = MeshRenderScratch.acquire(model.bakedBones.size())) {
            renderModelInto(selectPart(result, renderPartMask), localPose, null, true, model, boneParams, stateBuffer,
                    packedLight, textureIndex, lease);
        }
        return result.build();
    }

    public record HandMeshes(PreparedModelMesh left, PreparedModelMesh right, PreparedModelMesh background) {}

    public static HandMeshes prepareHands(PoseStack.Pose pose, GeoModel model, float[] params, float[] pivots, int light, int overlay) {
        return prepareHands(pose, model, params, pivots, light, overlay, -1);
    }

    public static HandMeshes prepareHands(PoseStack.Pose pose, GeoModel model, float[] params, float[] pivots,
            int light, int overlay, int textureIndex) {
        var left = model.hasCustomLeftHand ? new PreparedModelMesh.Builder(overlay, 1, 1, 1, 1) : null;
        var right = model.hasCustomRightHand ? new PreparedModelMesh.Builder(overlay, 1, 1, 1, 1) : null;
        var background = model.hasCustomLimbs ? new PreparedModelMesh.Builder(overlay, 1, 1, 1, 1) : null;
        if ((left != null || right != null || background != null) && model.bakedBones != null && !model.bakedBones.isEmpty()) {
            VertexSink shared = (x, y, z, u, v, packedLight, nx, ny, nz, flags) -> {
                if (left != null) left.vertex(x, y, z, u, v, packedLight, nx, ny, nz, flags);
                if (right != null) right.vertex(x, y, z, u, v, packedLight, nx, ny, nz, flags);
                if (background != null) background.vertex(x, y, z, u, v, packedLight, nx, ny, nz, flags);
            };
            try (var scratch = MeshRenderScratch.acquire(model.bakedBones.size())) {
                renderModelInto(part -> switch (part) {
                    case LayerTypeConstants.TYPE_LEFT -> left;
                    case LayerTypeConstants.TYPE_RIGHT -> right;
                    case 3 -> shared;
                    default -> null;
                }, pose, null, true, model, params, pivots, light, textureIndex, scratch);
            }
        }
        return new HandMeshes(left == null ? null : left.build(), right == null ? null : right.build(),
                background == null ? null : background.build());
    }

    /** Native deferred submission: callbacks only read owned geometry, never a live model or pool. */
    public static void submitPreparedMesh(OrderedSubmitNodeCollector nodes, PoseStack worldPose,
            Matrix4fc projection, PreparedModelMesh mesh, RenderType type, boolean disableCulling,
            int outlineColor) {
        if (mesh.isEmpty()) return;
        Identifier texture = CustomEntityTranslucentRenderType.alphaPassesReady()
                ? CustomEntityTranslucentRenderType.textureOf(type) : null;
        int passes = mesh.alphaPasses();
        var submission = PreparedModelMesh.SubmissionPose.capture(worldPose.last(), projection, disableCulling);
        PoseStack identity = new PoseStack();
        if (outlineColor == 0) {
            if (texture == null) {
                nodes.submitCustomGeometry(identity, type,
                        (pose, consumer) -> mesh.emitTransformed(consumer, submission, 0));
                return;
            }
            // Disjoint passes transform each face only once. Keep a shared copy for outlines
            // and faces with both opaque and translucent pixels.
            if (!mesh.hasSharedFaces()) {
                if ((passes & TextureAlpha.OPAQUE_PASS) != 0) {
                    nodes.submitCustomGeometry(identity, CustomEntityTranslucentRenderType.opaquePass(texture),
                            (pose, consumer) -> mesh.emitTransformed(consumer, submission, TextureAlpha.OPAQUE_PASS));
                }
                if ((passes & TextureAlpha.TRANSPARENT_PASS) != 0) {
                    nodes.submitCustomGeometry(identity, CustomEntityTranslucentRenderType.transparentPass(texture),
                            (pose, consumer) -> mesh.emitTransformed(consumer, submission, TextureAlpha.TRANSPARENT_PASS));
                }
                return;
            }
        }

        PreparedModelMesh transformed = mesh.transformed(submission);
        if (transformed.isEmpty()) return;
        if (texture != null) {
            int visiblePasses = transformed.alphaPasses();
            if ((visiblePasses & TextureAlpha.OPAQUE_PASS) != 0) {
                nodes.submitCustomGeometry(identity, CustomEntityTranslucentRenderType.opaquePass(texture),
                        (pose, consumer) -> transformed.emitPass(consumer, TextureAlpha.OPAQUE_PASS));
            }
            if ((visiblePasses & TextureAlpha.TRANSPARENT_PASS) != 0) {
                nodes.submitCustomGeometry(identity, CustomEntityTranslucentRenderType.transparentPass(texture),
                        (pose, consumer) -> transformed.emitPass(consumer, TextureAlpha.TRANSPARENT_PASS));
            }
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
        try (MeshRenderScratch lease = MeshRenderScratch.acquire(mesh.bakedBones.size())) {
            VertexSink sink = (x, y, z, u, v, light, nx, ny, nz, flags) -> vertexConsumer
                    .addVertex(x, y, z).setColor(r, g, b, a).setUv(u, v)
                    .setOverlay(packedOverlay).setLight(light).setNormal(nx, ny, nz);
            renderModelInto(selectPart(sink, renderPartMask), pose, projectionMatrix,
                    isCompatMode || (!isPreview && IrisCompat.isRenderingShadowPass()), mesh,
                    boneParams, stateBuffer, packedLight, -1, lease);
        }
    }

    private static IntFunction<VertexSink> selectPart(VertexSink sink, int mask) {
        return part -> mask == 0 || part == mask || part == 3 ? sink : null;
    }

    private static void renderModelInto(IntFunction<VertexSink> parts, PoseStack.Pose pose, Matrix4fc projection,
            boolean disableCulling, GeoModel mesh, float[] boneParams, float[] stateBuffer,
            int packedLight, int textureIndex, MeshRenderScratch scratch) {
        Matrix4f rootPoseMat = pose.pose();
        Matrix3f rootNormalMC = pose.normal();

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

        for (int i = 0; i < mesh.bakedBones.size(); i++) {
            GeoModel.BakedBone bone = mesh.bakedBones.get(i);
            VertexSink sink = bone.cubes.isEmpty() ? null : parts.apply(bone.partMask);
            if (sink == null && (stateBuffer == null || boneParams[i * 12 + 11] == 0f)) continue;
            resolveBoneMatrix(i, mesh.bakedBones, boneParams, stateBuffer, scratch);
            if (sink == null || !boneVisible[i]) continue;

            Matrix4f localBoneMat = boneLocalTransforms[i];
            globalBoneMat.set(rootPoseMat).mul(localBoneMat);
            if (!disableCulling && projection != null) projBoneMat.set(projection).mul(globalBoneMat);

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
                    int flags = PreparedModelMesh.quadFlags(cube.cullable, mesh.alphaPasses(quad, textureIndex));
                    for (int v = 0; v < 4; v++) {
                        int positionOffset = v * 3;
                        int uvOffset = v * 2;
                        tempPos.set(quad.positions[positionOffset], quad.positions[positionOffset + 1], quad.positions[positionOffset + 2], 1.0f).mul(globalBoneMat);
                        sink.vertex(tempPos.x(), tempPos.y(), tempPos.z(), quad.uvs[uvOffset],
                                quad.uvs[uvOffset + 1], currentPackedLight, tempNorm.x(), tempNorm.y(),
                                tempNorm.z(), flags);
                    }
                }
            }
        }
    }

    private static void resolveBoneMatrix(int index, java.util.List<GeoModel.BakedBone> bones,
            float[] params, float[] states, MeshRenderScratch scratch) {
        int depth = 0;
        while (index != -1 && !scratch.calculated[index]) {
            if (depth == bones.size()) throw new IllegalArgumentException("Cyclic bone hierarchy");
            scratch.ancestors[depth++] = index;
            index = bones.get(index).parentIdx;
        }
        while (depth > 0) {
            int child = scratch.ancestors[--depth];
            GeoModel.BakedBone bone = bones.get(child);
            Matrix4f parent = index == -1 ? scratch.identity : scratch.matrices[index];
            applyBone(child, bone, params, scratch.matrices[child].set(parent), index == -1 || scratch.childrenVisible[index],
                    scratch.visible, scratch.childrenVisible, states);
            scratch.calculated[child] = true;
            index = child;
        }
    }

    /** Public transform/visibility helper retained for consumers of the Java model API. */
    public static Matrix4f calculateBoneMatrix(int idx, java.util.List<GeoModel.BakedBone> bones, float[] boneParams, Matrix4f[] cache, boolean[] visibleCache, boolean[] childrenVisibleCache, Matrix4f rootPose, float[] stateBuffer) {
        if (cache[idx] != null) return cache[idx];
        GeoModel.BakedBone bone = bones.get(idx);
        Matrix4f parent = bone.parentIdx == -1 ? rootPose : calculateBoneMatrix(bone.parentIdx, bones, boneParams, cache,
                visibleCache, childrenVisibleCache, rootPose, stateBuffer);
        Matrix4f local = new Matrix4f(parent);
        applyBone(idx, bone, boneParams, local, bone.parentIdx == -1 || childrenVisibleCache[bone.parentIdx],
                visibleCache, childrenVisibleCache, stateBuffer);
        return cache[idx] = local;
    }

    private static void applyBone(int idx, GeoModel.BakedBone bone, float[] boneParams, Matrix4f localMat,
            boolean ancestorsVisible, boolean[] visibleCache, boolean[] childrenVisibleCache, float[] stateBuffer) {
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

        visibleCache[idx] = isVisible;
        if (animRx == 0 && animRy == 0 && animRz == 0 && animTx == 0 && animTy == 0 && animTz == 0
                && animSx == 1 && animSy == 1 && animSz == 1 && (!trackTransform || stateBuffer == null)) {
            return;
        }

        localMat.translate(
                (bone.pivotX - animTx) * 0.0625f,
                (bone.pivotY + animTy) * 0.0625f,
                (bone.pivotZ + animTz) * 0.0625f
        );
        if (animRz != 0.0f) localMat.rotateZ(animRz);
        if (animRy != 0.0f) localMat.rotateY(animRy);
        if (animRx != 0.0f) localMat.rotateX(animRx);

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
    }

}
