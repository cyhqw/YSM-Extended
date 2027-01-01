package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.GpuCapability;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL32;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;

/** OpenGL 3.2 skinning for 1.21.1's immediate entity and first-person draws. */
public final class GpuSkinRenderer {
    public static final ResourceLocation SHADER_LOCATION = ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "model_skin");
    private static final int BONE_BYTES = 128;
    private static final int PALETTE_BYTES = GpuSkinMesh.BATCH_SIZE * BONE_BYTES;
    private static final long MIN_IDLE_NANOS = 1_000_000_000L;
    private static final long MAX_IDLE_NANOS = 30_000_000_000L;
    private static final long RETRY_NANOS = 2_000_000_000L;
    private static final LinkedHashMap<GpuSkinMesh.Key, GpuSkinMesh> meshes = new LinkedHashMap<>(16, 0.75f, true);
    private static final GpuMemoryPressure memoryPressure = new GpuMemoryPressure();
    private static ShaderInstance shader;
    private static int palette;
    private static int stride;
    private static boolean failed;
    private static volatile boolean reloaded;
    private static long retryUploadsAt;
    private static long frameTime;

    private GpuSkinRenderer() {}

    public static void setShader(ShaderInstance instance) {
        shader = instance;
        reload();
    }

    public static void shaderFailed(Throwable failure) {
        shader = null;
        YesSteveModel.LOGGER.warn("[YSM] Could not load the skin shader, using CPU rendering", failure);
    }

    public static void reload() {
        reloaded = true;
    }

    static boolean enabled() {
        return shader != null && !failed && !reloaded && RenderSystem.isOnRenderThread()
                && GeneralConfig.GPU_RENDERING != null && GeneralConfig.GPU_RENDERING.get()
                && GpuCapability.isAvailable() && IrisCompat.allowsCustomPipelines();
    }

    public static void beginFrame() {
        long previousFrame = frameTime;
        frameTime = System.nanoTime();
        if (reloaded) {
            reloaded = false;
            failed = false;
            close();
        }
        if (palette == 0 && meshes.isEmpty()) return;
        if (!enabled()) close();
        else if (!meshes.isEmpty()) evictIdle(previousFrame);
    }

    static boolean draw(MultiBufferSource.BufferSource buffers, RenderType type, SkinPose skin,
                        PreparedModelMesh.SubmissionPose pose) {
        if (!enabled()) return false;
        // Match getBuffer's ordering without flushing fixed buffers owned by the host.
        buffers.endLastBatch();
        try (Bindings ignored = new Bindings()) {
            if (palette == 0) {
                int block = GL31.glGetUniformBlockIndex(shader.getId(), "YsmBones");
                if (block == GL31.GL_INVALID_INDEX) throw new IllegalStateException("Missing YsmBones uniform block");
                GL31.glUniformBlockBinding(shader.getId(), block, 0);
                stride = Mth.roundToward(PALETTE_BYTES, GL11.glGetInteger(GL31.GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT));
                palette = GL15.glGenBuffers();
            }
            GpuSkinMesh mesh = meshFor(skin);
            if (mesh == null) return false;
            GL30.glBindVertexArray(mesh.vao);
            var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
            indices.bind(mesh.maxIndices);
            if (!uploadBones(mesh, skin, pose)) {
                retryUploadsAt = frameTime + RETRY_NANOS;
                return false;
            }
            int indexType = indices.type().asGLType;
            if (type instanceof CustomEntityTranslucentRenderType translucent) {
                ResourceLocation texture = translucent.texture();
                drawPass(CustomEntityTranslucentRenderType.opaquePass(texture), 1, mesh, skin, indexType);
                drawPass(CustomEntityTranslucentRenderType.transparentPass(texture), 2, mesh, skin, indexType);
            } else {
                drawPass(type, 0, mesh, skin, indexType);
            }
            return true;
        } catch (RuntimeException | LinkageError failure) {
            failed = true;
            YesSteveModel.LOGGER.warn("[YSM] GPU skinning failed, using CPU rendering until resource reload", failure);
            return false;
        }
    }

    private static GpuSkinMesh meshFor(SkinPose skin) {
        var key = new GpuSkinMesh.Key(skin.geometry, skin.textureIndex);
        GpuSkinMesh mesh = meshes.get(key);
        if (mesh == null) {
            if (uploadsPaused()) return null;
            long bytes = key.vertexBytes();
            if (bytes == 0 || bytes > Integer.MAX_VALUE) return null;
            mesh = GpuSkinMesh.upload(key, (int) bytes, shader.getId());
            if (mesh == null) {
                retryUploadsAt = frameTime + RETRY_NANOS;
                return null;
            }
            meshes.put(key, mesh);
        }
        mesh.lastUsed = frameTime;
        return mesh;
    }

    private static boolean uploadBones(GpuSkinMesh mesh, SkinPose skin, PreparedModelMesh.SubmissionPose pose) {
        // Orphan the old storage. Both alpha passes share this draw's aligned palette ranges.
        int size = Math.multiplyExact(mesh.batches.size(), stride);
        GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, palette);
        GL15.glBufferData(GL31.GL_UNIFORM_BUFFER, size, GL15.GL_STREAM_DRAW);
        ByteBuffer buffer = GL30.glMapBufferRange(GL31.GL_UNIFORM_BUFFER, 0L, size, GL30.GL_MAP_WRITE_BIT);
        if (buffer == null) return false;
        boolean valid;
        try {
            Matrix4f transform = new Matrix4f();
            Matrix3f normal = new Matrix3f();
            int flags = pose.projected() == null ? 1 : 3;
            for (int i = 0; i < mesh.batches.size(); i++) {
                var batch = mesh.batches.get(i);
                if (!batch.visible(skin)) continue;
                for (int slot = 0; slot < batch.bones().length; slot++) {
                    int offset = i * stride + slot * BONE_BYTES;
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
            }
        } finally {
            valid = GL15.glUnmapBuffer(GL31.GL_UNIFORM_BUFFER);
        }
        return valid;
    }

    private static void drawPass(RenderType type, int pass, GpuSkinMesh mesh, SkinPose skin, int indexType) {
        type.setupRenderState();
        try {
            shader.setDefaultUniforms(VertexFormat.Mode.QUADS, RenderSystem.getModelViewMatrix(),
                    RenderSystem.getProjectionMatrix(), Minecraft.getInstance().getWindow());
            shader.safeGetUniform("AlphaPass").set(pass);
            shader.apply();
            for (int i = 0; i < mesh.batches.size(); i++) {
                var batch = mesh.batches.get(i);
                var range = pass == 2 ? batch.transparent() : batch.opaque();
                if (range.indexCount() == 0 || !batch.visible(skin)) continue;
                GL30.glBindBufferRange(GL31.GL_UNIFORM_BUFFER, 0, palette, (long) i * stride, PALETTE_BYTES);
                GL32.glDrawElementsBaseVertex(GL11.GL_TRIANGLES, range.indexCount(), indexType, 0L, range.baseVertex());
            }
        } finally {
            shader.clear();
            type.clearRenderState();
        }
    }

    /** Restoring the original VAO also restores its element buffer and BufferUploader's cached binding. */
    private static final class Bindings implements AutoCloseable {
        private final int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        private final int vertices = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        private final int uniforms = GL11.glGetInteger(GL31.GL_UNIFORM_BUFFER_BINDING);
        private final int block = GL30.glGetIntegeri(GL31.GL_UNIFORM_BUFFER_BINDING, 0);
        private final long offset = block == 0 ? 0 : GL32.glGetInteger64i(GL31.GL_UNIFORM_BUFFER_START, 0);
        private final long bytes = block == 0 ? 0 : GL32.glGetInteger64i(GL31.GL_UNIFORM_BUFFER_SIZE, 0);

        @Override
        public void close() {
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertices);
            if (bytes > 0) GL30.glBindBufferRange(GL31.GL_UNIFORM_BUFFER, 0, block, offset, bytes);
            else GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, 0, block);
            GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, uniforms);
        }
    }

    private static boolean uploadsPaused() {
        return retryUploadsAt != 0 && frameTime < retryUploadsAt;
    }

    private static void evictIdle(long previousFrame) {
        // Access order puts every mesh needed in the preceding frame at the end.
        long oldest = meshes.sequencedValues().getFirst().lastUsed;
        long cutoff = frameTime - MAX_IDLE_NANOS;
        if (oldest >= cutoff) {
            if (oldest >= previousFrame) return;
            // Memory pressure changes the grace period for out-of-view models only.
            long grace = uploadsPaused() ? 0 : Math.max(MIN_IDLE_NANOS,
                    (long) (MAX_IDLE_NANOS * memoryPressure.availableFraction(frameTime)));
            cutoff = Math.min(previousFrame, frameTime - grace);
            if (oldest >= cutoff) return;
        }
        var iterator = meshes.values().iterator();
        while (iterator.hasNext()) {
            var mesh = iterator.next();
            if (mesh.lastUsed >= cutoff) break;
            iterator.remove();
            mesh.close();
        }
    }

    public static void close() {
        meshes.values().forEach(GpuSkinMesh::close);
        meshes.clear();
        if (palette != 0) GL15.glDeleteBuffers(palette);
        palette = 0;
        retryUploadsAt = 0;
    }
}
