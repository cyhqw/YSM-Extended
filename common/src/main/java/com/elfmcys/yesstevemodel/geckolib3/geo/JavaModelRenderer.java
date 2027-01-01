package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.client.texture.TextureAlpha;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCompat;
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
import org.joml.Matrix4fc;

import java.util.List;
import java.util.function.IntPredicate;

/** Resolves bone poses once for both the GPU and CPU rendering paths. */
public class JavaModelRenderer {
    private static final PoseStack.Pose IDENTITY = new PoseStack().last();

    private interface BoneSink {
        void draw(int index, int part, BakedGeometry geometry, int light);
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
        int color = PreparedModelMesh.packColor(red, green, blue, alpha);
        if (model.bakedBones == null || model.bakedBones.isEmpty()) {
            return new PreparedModelMesh(List.of(), packedOverlay, color);
        }
        var parts = new SkinPose.Builder(model, textureIndex, packedOverlay, color, GpuSkinRenderer.enabled());
        try (var scratch = MeshRenderScratch.acquire(model.bakedBones.size())) {
            renderModelInto(selectPart(renderPartMask), (index, mask, geometry, light) -> parts.add(index, light, scratch),
                    localPose, null, model, boneParams, stateBuffer, packedLight, scratch);
        }
        return parts.build();
    }

    public record HandMeshes(PreparedModelMesh left, PreparedModelMesh right, PreparedModelMesh background) {}

    public static HandMeshes prepareHands(PoseStack.Pose pose, GeoModel model, float[] params, float[] pivots, int light, int overlay) {
        return prepareHands(pose, model, params, pivots, light, overlay, -1);
    }

    public static HandMeshes prepareHands(PoseStack.Pose pose, GeoModel model, float[] params, float[] pivots,
            int light, int overlay, int textureIndex) {
        if (model.bakedBones == null || model.bakedBones.isEmpty()) {
            var empty = new PreparedModelMesh(List.of(), overlay, -1);
            return new HandMeshes(model.hasCustomLeftHand ? empty : null, model.hasCustomRightHand ? empty : null,
                    model.hasCustomLimbs ? empty : null);
        }
        boolean gpu = GpuSkinRenderer.enabled();
        var left = model.hasCustomLeftHand ? new SkinPose.Builder(model, textureIndex, overlay, -1, gpu) : null;
        var right = model.hasCustomRightHand ? new SkinPose.Builder(model, textureIndex, overlay, -1, gpu) : null;
        var background = model.hasCustomLimbs ? new SkinPose.Builder(model, textureIndex, overlay, -1, gpu) : null;
        if (left != null || right != null || background != null) {
            IntPredicate selected = part -> switch (part) {
                case LayerTypeConstants.TYPE_LEFT -> left != null;
                case LayerTypeConstants.TYPE_RIGHT -> right != null;
                case 3 -> true;
                default -> false;
            };
            try (var scratch = MeshRenderScratch.acquire(model.bakedBones.size())) {
                renderModelInto(selected, (index, part, geometry, packedLight) -> {
                    if (part == 3) {
                        var shared = background != null ? background : left != null ? left : right;
                        shared.add(index, packedLight, scratch);
                        if (left != null && left != shared) left.share(index, shared);
                        if (right != null && right != shared) right.share(index, shared);
                    } else if (part == LayerTypeConstants.TYPE_LEFT) {
                        left.add(index, packedLight, scratch);
                    } else {
                        right.add(index, packedLight, scratch);
                    }
                }, pose, null, model, params, pivots, light, scratch);
            }
        }
        return new HandMeshes(handMesh(left), handMesh(right), handMesh(background));
    }

    private static PreparedModelMesh handMesh(SkinPose.Builder parts) {
        return parts == null ? null : parts.build();
    }

    private interface PassEmitter {
        void emit(VertexConsumer consumer, int pass);
    }

    private static boolean splitAlphaPasses() {
        // Keep the host's shader and batch ownership when Iris supplies its world or hand programs.
        return CustomEntityTranslucentRenderType.alphaPassesReady()
                && IrisCompat.allowsCustomPipelines();
    }

    private static boolean isPreview() {
        return ModelPreviewRenderer.isPreview() || ModelPreviewRenderer.isExtraPlayer();
    }

    private static Matrix4f viewProjection() {
        return new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
    }

    private static void drawAlphaPasses(MultiBufferSource.BufferSource buffers, ResourceLocation texture,
                                        int passes, PassEmitter emitter) {
        if ((passes & TextureAlpha.OPAQUE_PASS) != 0) {
            RenderType opaque = CustomEntityTranslucentRenderType.opaquePass(texture);
            emitter.emit(buffers.getBuffer(opaque), TextureAlpha.OPAQUE_PASS);
            buffers.endBatch(opaque);
        }
        if ((passes & TextureAlpha.TRANSPARENT_PASS) != 0) {
            RenderType transparent = CustomEntityTranslucentRenderType.transparentPass(texture);
            emitter.emit(buffers.getBuffer(transparent), TextureAlpha.TRANSPARENT_PASS);
            buffers.endBatch(transparent);
        }
    }

    /** Hands reuse the same frozen pose for both eyes and any extra first-person passes. */
    public static void renderPreparedHand(MultiBufferSource buffers, PoseStack.Pose pose,
                                          PreparedModelMesh mesh, ResourceLocation texture) {
        boolean capture = RealCameraCompat.isVertexCapture(buffers);
        if (capture || !(buffers instanceof MultiBufferSource.BufferSource immediate) || !splitAlphaPasses()) {
            var transform = PreparedModelMesh.SubmissionPose.capture(pose, viewProjection(),
                    capture || IrisCompat.isShaderPackInUse());
            RenderType type = capture ? RenderType.entityTranslucent(texture) : CustomEntityTranslucentRenderType.get(texture);
            mesh.emitTransformed(buffers.getBuffer(type), transform, 0);
            return;
        }
        drawPrepared(immediate, pose, mesh, CustomEntityTranslucentRenderType.get(texture));
    }

    private static void drawPrepared(MultiBufferSource.BufferSource buffers, PoseStack.Pose pose,
                                     PreparedModelMesh mesh, RenderType type) {
        if (mesh.isEmpty()) return;
        var transform = PreparedModelMesh.SubmissionPose.capture(pose, viewProjection(), isPreview());
        if (mesh.skin != null && GpuSkinRenderer.draw(buffers, type, mesh.skin, transform)) return;
        if (!(type instanceof CustomEntityTranslucentRenderType translucent)) {
            mesh.emitTransformed(buffers.getBuffer(type), transform, 0);
        } else if (mesh.hasSharedTransforms()) {
            PreparedModelMesh transformed = mesh.transformed(transform);
            drawAlphaPasses(buffers, translucent.texture(), transformed.alphaPasses(), transformed::emitPass);
        } else {
            drawAlphaPasses(buffers, translucent.texture(), mesh.alphaPasses(),
                    (consumer, pass) -> mesh.emitTransformed(consumer, transform, pass));
        }
    }

    static void renderCutout(MultiBufferSource.BufferSource buffers, RenderType type, PoseStack.Pose pose,
            GeoModel model, float[] boneParams, float[] stateBuffer, int packedLight, int packedOverlay,
            float red, float green, float blue, float alpha) {
        var mesh = prepareMesh(IDENTITY, model, boneParams, stateBuffer, 0, packedLight, packedOverlay,
                red, green, blue, alpha);
        drawPrepared(buffers, pose, mesh, type);
    }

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
        if (!(buffers instanceof MultiBufferSource.BufferSource immediate) || !splitAlphaPasses()) {
            // Outline and other wrapped consumers retain their own geometry routing.
            renderMesh(buffers.getBuffer(CustomEntityTranslucentRenderType.get(texture)), pose, model,
                    boneParams, stateBuffer, textureIndex, renderPartMask, packedLight, packedOverlay,
                    red, green, blue, alpha, texture);
            return;
        }
        var mesh = prepareMesh(IDENTITY, model, boneParams, stateBuffer, renderPartMask, packedLight,
                packedOverlay, red, green, blue, alpha, textureIndex);
        drawPrepared(immediate, pose, mesh, CustomEntityTranslucentRenderType.get(texture));
    }

    public static void renderMesh(VertexConsumer buffer, PoseStack.Pose pose, GeoModel model, float[] boneParams, float[] stateBuffer, int textureIndex, int renderPartMask, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        renderMesh(buffer, pose, model, boneParams, stateBuffer, textureIndex, renderPartMask, packedLight, packedOverlay, red, green, blue, alpha, null);
    }

    public static void renderMesh(VertexConsumer buffer, PoseStack.Pose pose, GeoModel model, float[] boneParams, float[] stateBuffer, int textureIndex, int renderPartMask, int packedLight, int packedOverlay, float red, float green, float blue, float alpha, ResourceLocation textureLocation) {
        boolean isPreview = isPreview();
        renderModel(buffer, pose, viewProjection(), false, model, boneParams,
                stateBuffer, textureIndex, renderPartMask, packedLight, packedOverlay,
                red, green, blue, alpha, isPreview);
    }

    /** Vertex collectors need every face, independently of the current projection. */
    public static void renderCapturedMesh(VertexConsumer buffer, PoseStack.Pose pose, GeoModel model,
            float[] boneParams, float[] stateBuffer, int textureIndex, int renderPartMask,
            int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        renderModel(buffer, pose, null, true, model, boneParams, stateBuffer,
                textureIndex, renderPartMask, packedLight, packedOverlay, red, green, blue, alpha,
                isPreview());
    }

    public static void renderModel(
            VertexConsumer vertexConsumer,
            PoseStack.Pose pose,
            Matrix4f projectionMatrix,
            boolean isCompatMode,
            GeoModel mesh,
            float[] boneParams,
            float[] stateBuffer,
            int textureIndex, int renderPartMask,
            int packedLight, int packedOverlay,
            float r, float g, float b, float a,
            boolean isPreview) {

        if (mesh.bakedBones == null || mesh.bakedBones.isEmpty()) return;
        int color = PreparedModelMesh.packColor(r, g, b, a);
        boolean disableCulling = isCompatMode || isPreview || IrisCompat.isRenderingShadowPass();
        Matrix4fc projection = disableCulling ? null : projectionMatrix;
        if (!disableCulling && projection == null) projection = viewProjection();
        try (var scratch = MeshRenderScratch.acquire(mesh.bakedBones.size())) {
            var current = new PreparedModelMesh.SubmissionPose(scratch.globalBone, scratch.globalNormal,
                    projection == null ? null : scratch.projectedBone);
            renderModelInto(selectPart(renderPartMask), (index, mask, geometry, light) ->
                    PreparedModelMesh.Part.unposed(geometry, light).emit(vertexConsumer, color, packedOverlay, 0, current, scratch),
                    pose, projection, mesh, boneParams, stateBuffer, packedLight, scratch);
        }
    }

    private static IntPredicate selectPart(int mask) {
        return part -> mask == 0 || part == mask || part == 3;
    }

    private static void renderModelInto(IntPredicate selected, BoneSink sink, PoseStack.Pose pose, Matrix4fc projection,
            GeoModel mesh, float[] boneParams, float[] stateBuffer, int packedLight, MeshRenderScratch scratch) {
        Matrix4f rootPose = pose.pose();
        Matrix3f rootNormal = pose.normal();
        Matrix4f previous = null;
        for (int i = 0; i < mesh.bakedBones.size(); i++) {
            GeoModel.BakedBone bone = mesh.bakedBones.get(i);
            int offset = i * 12;
            boolean draw = bone.geometry.faceCount() > 0 && selected.test(bone.partMask);
            if (!draw && (stateBuffer == null || boneParams[offset + 11] == 0f)) continue;
            // A visible child will resolve a hidden parent if it needs the inherited transform.
            if (boneParams[offset + 9] != 0f) continue;
            resolveBoneMatrix(i, mesh.bakedBones, boneParams, stateBuffer, scratch);
            if (!draw || !scratch.visible[i]) continue;

            Matrix4f local = scratch.resolved[i];
            if (local != previous) {
                scratch.globalBone.set(rootPose).mul(local);
                if (projection != null) scratch.projectedBone.set(projection).mul(scratch.globalBone);
                local.normal(scratch.localNormal);
                scratch.globalNormal.set(rootNormal).mul(scratch.localNormal);
                previous = local;
            }
            sink.draw(i, bone.partMask, bone.geometry, bone.glow ? LightTexture.FULL_BRIGHT : packedLight);
        }
    }

    private static void resolveBoneMatrix(int index, List<GeoModel.BakedBone> bones,
            float[] params, float[] states, MeshRenderScratch scratch) {
        int depth = 0;
        while (index != -1 && scratch.resolved[index] == null) {
            if (depth == bones.size()) throw new IllegalArgumentException("Cyclic bone hierarchy");
            scratch.ancestors[depth++] = index;
            index = bones.get(index).parentIdx;
        }
        while (depth > 0) {
            int child = scratch.ancestors[--depth];
            Matrix4f parent = index == -1 ? scratch.identity : scratch.resolved[index];
            scratch.resolved[child] = applyBone(child, bones.get(child), params, parent, scratch.matrices[child],
                    index == -1 || scratch.childrenVisible[index], scratch.visible, scratch.childrenVisible, states, true);
            index = child;
        }
    }

    /** Public transform/visibility helper retained for consumers of the Java model API. */
    public static Matrix4f calculateBoneMatrix(int idx, List<GeoModel.BakedBone> bones, float[] boneParams, Matrix4f[] cache, boolean[] visibleCache, boolean[] childrenVisibleCache, Matrix4f rootPose, float[] stateBuffer) {
        if (cache[idx] != null) return cache[idx];
        GeoModel.BakedBone bone = bones.get(idx);
        Matrix4f parent = bone.parentIdx == -1 ? rootPose : calculateBoneMatrix(bone.parentIdx, bones, boneParams, cache,
                visibleCache, childrenVisibleCache, rootPose, stateBuffer);
        return cache[idx] = applyBone(idx, bone, boneParams, parent, new Matrix4f(),
                bone.parentIdx == -1 || childrenVisibleCache[bone.parentIdx], visibleCache, childrenVisibleCache,
                stateBuffer, false);
    }

    private static Matrix4f applyBone(int idx, GeoModel.BakedBone bone, float[] boneParams, Matrix4f parent,
            Matrix4f localMat, boolean ancestorsVisible, boolean[] visibleCache, boolean[] childrenVisibleCache,
            float[] stateBuffer, boolean shareParent) {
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
        if (shareParent && !isVisible && !childrenVisibleCache[idx]) return parent;
        if (animRx == 0 && animRy == 0 && animRz == 0 && animTx == 0 && animTy == 0 && animTz == 0
                && animSx == 1 && animSy == 1 && animSz == 1 && (!trackTransform || stateBuffer == null)) {
            return shareParent ? parent : localMat.set(parent);
        }

        localMat.set(parent).translate(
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
                stateBuffer[offset] = -localMat.m30() * 16;
                stateBuffer[offset + 1] = localMat.m31() * 16;
                stateBuffer[offset + 2] = localMat.m32() * 16;
            }
        }

        return localMat.translate(-bone.pivotX / 16f, -bone.pivotY / 16f, -bone.pivotZ / 16f);
    }

}
