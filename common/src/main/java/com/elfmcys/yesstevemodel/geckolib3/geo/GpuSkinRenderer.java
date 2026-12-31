package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.client.texture.TextureAlpha;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCapture;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.GpuCapability;
import com.mojang.blaze3d.GpuOutOfMemoryException;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.feature.submit.BatchableSubmit;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;

/** Uses the host's solid/translucent phases and preserves the CPU collector for unsupported draws. */
public final class GpuSkinRenderer extends RenderTypeFeatureRenderer<GpuSkinRenderer.Submit> {
    public static final FeatureRendererType<Submit> TYPE = FeatureRendererType.create("YSM GPU skinning");
    private static final int BONE_BYTES = 128;
    private static final int PALETTE_BYTES = GpuSkinMesh.BATCH_SIZE * BONE_BYTES;
    private static final long MIN_IDLE_NANOS = 1_000_000_000L;
    private static final long MAX_IDLE_NANOS = 30_000_000_000L;
    private static final long RETRY_NANOS = 2_000_000_000L;
    private static final List<GpuSkinRenderer> ACTIVE_RENDERERS = new ArrayList<>();
    private static boolean failed;
    private static int generation;
    private static long displayedFrame = System.nanoTime();

    private final LinkedHashMap<GpuSkinMesh.Key, GpuSkinMesh> meshes = new LinkedHashMap<>(16, 0.75f, true);
    private final GpuMemoryPressure memoryPressure = new GpuMemoryPressure();
    private final Set<GpuSkinMesh.Key> rejectedThisFrame = new HashSet<>();
    private final Map<Instance, Upload> uploads = new IdentityHashMap<>();
    private final List<List<Draw>> groups = new ArrayList<>();
    private boolean paletteAllocationFailed;
    private long meshBytes;
    private long retryUploadsAt;
    private long frameTime;
    private int currentGeneration;

    public static void beginFrame() {
        displayedFrame = System.nanoTime();
        // Menus can render for minutes without preparing any featured geometry.
        // Closing a renderer removes it from this render-thread-only list.
        for (int i = ACTIVE_RENDERERS.size() - 1; i >= 0; i--) ACTIVE_RENDERERS.get(i).advanceFrame();
    }

    public static void reload() {
        generation++;
        failed = false;
    }

    static boolean enabled() {
        return GpuSkinPipelines.ready() && !failed && GeneralConfig.GPU_RENDERING != null
                && GeneralConfig.GPU_RENDERING.get() && GpuCapability.isAvailable()
                && !RealCameraCapture.isCapturing() && IrisCompat.allowsCustomPipelines();
    }

    record Instance(PreparedModelMesh mesh, PreparedModelMesh.SubmissionPose pose) {}

    public record Submit(Instance instance, RenderType type, int pass) implements BatchableSubmit {
        @Override public Object batchKey() { return type; }
        @Override public FeatureRendererType<Submit> featureType() { return TYPE; }
    }

    static boolean submit(OrderedSubmitNodeCollector nodes, PreparedModelMesh mesh, PreparedModelMesh.SubmissionPose pose,
                          RenderType type, @Nullable Identifier texture) {
        if (!(nodes instanceof SubmitNodeCollection collection) || !enabled()) return false;
        Instance instance = new Instance(mesh, pose);
        if (texture == null) {
            if (type.hasBlending() || mesh.skin.textureIndex >= 0) return false;
            collection.solid.submit(new Submit(instance, type, 0));
        } else {
            collection.solid.submit(new Submit(instance, CustomEntityTranslucentRenderType.opaquePass(texture), 1));
            collection.translucentCustomGeometry.submit(new Submit(instance,
                    CustomEntityTranslucentRenderType.transparentPass(texture), 2));
        }
        return true;
    }

    @Override
    public void beginPrepare(FeatureFrameContext context) {
        advanceFrame();
    }

    private void advanceFrame() {
        // Hands and GUI previews may prepare several times before one GPU submission.
        if (frameTime == displayedFrame && currentGeneration == generation) return;
        long previousFrame = frameTime;
        frameTime = displayedFrame;
        rejectedThisFrame.clear();
        paletteAllocationFailed = false;
        if (currentGeneration != generation || !meshes.isEmpty() && !enabled()) {
            close();
            currentGeneration = generation;
            return;
        }
        if (meshes.isEmpty()) return;
        evictIdle(previousFrame);
        if (meshes.isEmpty()) ACTIVE_RENDERERS.remove(this);
    }

    @Override
    protected void buildGroup(FeatureFrameContext context, List<Submit> submits) {
        List<Draw> draws = new ArrayList<>(submits.size());
        groups.add(draws);
        for (Submit submit : submits) {
            Instance instance = submit.instance;
            if (enabled()) {
                try {
                    Draw draw = prepareDraw(submit);
                    if (draw != null) {
                        draws.add(draw);
                        continue;
                    }
                } catch (RuntimeException | LinkageError failure) {
                    disable(failure);
                }
            }
            // RenderTypeFeatureRenderer stages the original CPU draw in this same group and phase.
            int mask = switch (submit.pass) {
                case 1 -> TextureAlpha.OPAQUE_PASS;
                case 2 -> TextureAlpha.TRANSPARENT_PASS;
                default -> 0;
            };
            instance.mesh.emitTransformed(getVertexBuilder(submit.type), instance.pose, mask);
        }
    }

    private @Nullable Draw prepareDraw(Submit submit) {
        PreparedRenderType type = submit.type.prepare();
        // Other solid types can have custom samplers, culling or material effects.
        if (submit.pass == 0 && type.pipeline() != RenderPipelines.ENTITY_CUTOUT) return null;
        if (!RenderSystem.getDevice().precompilePipeline(GpuSkinPipelines.get(submit.pass)).isValid()) {
            throw new IllegalStateException("Could not compile YSM skinning pass " + submit.pass);
        }
        Upload upload = uploads.computeIfAbsent(submit.instance, this::upload);
        return upload == null ? null : new Draw(type, submit.pass, upload);
    }

    private static void disable(Throwable failure) {
        if (!failed) YesSteveModel.LOGGER.warn("[YSM] GPU skinning failed, using CPU rendering until resource reload", failure);
        failed = true;
    }

    private record Upload(GpuSkinMesh mesh, GpuBufferSlice[] bones) {}

    private @Nullable Upload upload(Instance instance) {
        if (paletteAllocationFailed) return null;
        SkinPose skin = instance.mesh.skin;
        GpuSkinMesh.Key key = new GpuSkinMesh.Key(skin.geometry, skin.textureIndex);
        GpuSkinMesh mesh = meshes.get(key);
        try {
            if (mesh == null) {
                mesh = uploadMesh(key);
                if (mesh == null) return null;
            }
            mesh.lastUsed = frameTime;
            return new Upload(mesh, uploadBones(mesh, instance));
        } catch (GpuOutOfMemoryException | IllegalStateException failure) {
            // The Vulkan backend can report allocation failures as IllegalStateException.
            if (!(failure instanceof GpuOutOfMemoryException) && !isVulkanOutOfMemory(failure.getMessage())) throw failure;
            retryUploadsAt = frameTime + RETRY_NANOS;
            // A failed mesh allocation still allows existing meshes to draw. Transient storage
            // becomes available again after the current submission retires.
            paletteAllocationFailed = mesh != null;
            return null;
        }
    }

    private @Nullable GpuSkinMesh uploadMesh(GpuSkinMesh.Key key) {
        if (uploadsPaused() || rejectedThisFrame.contains(key)) return null;
        long bytes = key.vertexBytes();
        // A single upload has to fit both the staging ByteBuffer and the device allocation.
        if (bytes == 0 || bytes > Integer.MAX_VALUE
                || bytes > RenderSystem.getDevice().getDeviceInfo().limits().maxMemoryAllocationSize()) {
            rejectedThisFrame.add(key);
            return null;
        }
        GpuSkinMesh mesh = GpuSkinMesh.upload(key, (int) bytes);
        if (meshes.isEmpty()) ACTIVE_RENDERERS.add(this);
        meshes.put(key, mesh);
        meshBytes += bytes;
        return mesh;
    }

    private static GpuBufferSlice[] uploadBones(GpuSkinMesh mesh, Instance instance) {
        // The encoder owns these slices until submission completes.
        var device = RenderSystem.getDevice();
        var memory = device.createCommandEncoder().transientMemory();
        int alignment = device.getDeviceInfo().limits().minUniformOffsetAlignment();
        SkinPose skin = instance.mesh.skin;
        var pose = instance.pose;
        Matrix4f transform = new Matrix4f();
        Matrix3f normal = new Matrix3f();
        int flags = pose.projected() == null ? 1 : 3;
        GpuBufferSlice[] slices = new GpuBufferSlice[mesh.batches.size()];
        for (int i = 0; i < slices.length; i++) {
            var batch = mesh.batches.get(i);
            if (!batch.visible(skin)) continue;
            try (var mapped = memory.allocateGpuMapped(PALETTE_BYTES, alignment, GpuBuffer.USAGE_UNIFORM)) {
                ByteBuffer buffer = mapped.data();
                for (int slot = 0; slot < batch.bones().length; slot++) {
                    int offset = slot * BONE_BYTES;
                    SkinPose.Bone bone = skin.bone(batch.bones()[slot]);
                    if (bone == null) {
                        buffer.putInt(offset + 124, 0);
                        continue;
                    }
                    transform.set(pose.position()).mul(bone.position()).get(offset, buffer);
                    normal.set(pose.normal()).mul(bone.normal()).get3x4(offset + 64, buffer);
                    buffer.putInt(offset + 112, bone.light());
                    buffer.putInt(offset + 116, skin.overlay);
                    buffer.putInt(offset + 120, skin.color);
                    buffer.putInt(offset + 124, flags);
                }
                slices[i] = mapped.slice();
            }
        }
        return slices;
    }

    @Override
    public void executeGroup(FeatureFrameContext context,
                             int groupIndex, List<Submit> submits, boolean strictlyOrdered) {
        super.executeGroup(context, groupIndex, submits, strictlyOrdered);
        for (Draw draw : groups.get(groupIndex)) {
            try {
                draw.execute();
            } catch (RuntimeException | LinkageError failure) {
                disable(failure);
            }
        }
    }

    private record Draw(PreparedRenderType type, int pass, Upload upload) {
        void execute() {
            var output = type.outputTarget().getRenderTarget();
            var color = RenderSystem.outputColorTextureOverride;
            if (color == null) color = output.getColorTextureView();
            var depth = RenderSystem.outputDepthTextureOverride;
            if (depth == null) depth = output.getDepthTextureView();
            var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
            var indexBuffer = indices.getBuffer(upload.mesh.maxIndices);
            try (RenderPass target = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                    () -> "YSM GPU skinning", color, Optional.empty(), output.useDepth ? depth : null, OptionalDouble.empty())) {
                target.setPipeline(GpuSkinPipelines.get(pass));
                var scissor = type.scissorState();
                if (scissor.enabled()) target.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
                RenderSystem.bindDefaultUniforms(target);
                target.setUniform("DynamicTransforms", type.dynamicTransforms());
                for (var texture : type.textures()) {
                    target.bindTexture(texture.name(), texture.textureView(), texture.sampler());
                }
                target.setVertexBuffer(0, upload.mesh.vertices.slice());
                target.setIndexBuffer(indexBuffer, indices.type());
                for (int i = 0; i < upload.mesh.batches.size(); i++) {
                    var batch = upload.mesh.batches.get(i);
                    var range = pass == 2 ? batch.transparent() : batch.opaque();
                    if (range.indexCount() == 0 || upload.bones[i] == null) continue;
                    target.setUniform("YsmBones", upload.bones[i]);
                    target.drawIndexed(range.indexCount(), 1, 0, range.baseVertex(), 0);
                }
            }
        }
    }

    private boolean uploadsPaused() {
        return retryUploadsAt != 0 && frameTime < retryUploadsAt;
    }

    private static boolean isVulkanOutOfMemory(@Nullable String message) {
        return message != null && (message.contains("VK_ERROR_OUT_OF_DEVICE_MEMORY")
                || message.contains("VK_ERROR_OUT_OF_HOST_MEMORY"));
    }

    private void evictIdle(long previousFrame) {
        // Access order puts every mesh needed in the preceding frame at the end.
        long oldest = meshes.sequencedValues().getFirst().lastUsed;
        long cutoff = frameTime - MAX_IDLE_NANOS;
        if (oldest >= cutoff) {
            if (oldest >= previousFrame) return;
            // Memory pressure changes the grace period for out-of-view models only.
            long grace = uploadsPaused() ? 0 : Math.max(MIN_IDLE_NANOS,
                    (long) (MAX_IDLE_NANOS * memoryPressure.availableFraction(frameTime, meshBytes)));
            cutoff = Math.min(previousFrame, frameTime - grace);
            if (oldest >= cutoff) return;
        }
        var iterator = meshes.values().iterator();
        while (iterator.hasNext()) {
            var mesh = iterator.next();
            if (mesh.lastUsed >= cutoff) break;
            iterator.remove();
            meshBytes -= mesh.vertices.size();
            mesh.close();
        }
    }

    @Override
    public void finishExecute(FeatureFrameContext context) {
        super.finishExecute(context);
        groups.clear();
        uploads.clear();
    }

    @Override
    public void close() {
        ACTIVE_RENDERERS.remove(this);
        meshes.values().forEach(GpuSkinMesh::close);
        meshes.clear();
        meshBytes = 0;
        rejectedThisFrame.clear();
        paletteAllocationFailed = false;
        retryUploadsAt = 0;
    }
}
