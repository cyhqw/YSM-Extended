package com.elfmcys.yesstevemodel.client.renderer.state;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;

import java.util.List;
import java.util.function.Consumer;

/** Owns extracted states, never live entities or animation callbacks. */
public final class PreviewSceneRenderState implements PictureInPictureRenderState {
    private final List<Entry> entries;
    private final int x0, y0, x1, y1;
    private final float scale, anchorX, anchorY;
    private final Matrix3x2f pose;
    private final Quaternionf cameraRotation;
    private final @Nullable ScreenRectangle scissorArea;
    private final @Nullable ScreenRectangle bounds;
    private final @Nullable Consumer<GpuTexture> capture;

    public PreviewSceneRenderState(List<? extends Entry> entries, int x0, int y0, int x1, int y1,
                                   float scale, float anchorX, float anchorY, Matrix3x2fc pose,
                                   @Nullable ScreenRectangle scissorArea, Quaternionfc cameraRotation) {
        this(entries, x0, y0, x1, y1, scale, anchorX, anchorY, pose, scissorArea, cameraRotation, null);
    }

    public PreviewSceneRenderState(List<? extends Entry> entries, int x0, int y0, int x1, int y1,
                                   float scale, float anchorX, float anchorY, Matrix3x2fc pose,
                                   @Nullable ScreenRectangle scissorArea, Quaternionfc cameraRotation,
                                   @Nullable Consumer<GpuTexture> capture) {
        this.entries = List.copyOf(entries);
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.scale = scale;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.pose = new Matrix3x2f(pose);
        this.cameraRotation = new Quaternionf(cameraRotation);
        this.capture = capture;
        this.scissorArea = scissorArea;
        ScreenRectangle transformed = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0)
                .transformMaxBounds(this.pose);
        this.bounds = scissorArea == null ? transformed : transformed.intersection(scissorArea);
    }

    public List<Entry> entries() { return entries; }
    public void publishTexture(GpuTexture texture) {
        if (capture != null) capture.accept(texture);
    }
    @Override public int x0() { return x0; }
    @Override public int y0() { return y0; }
    @Override public int x1() { return x1; }
    @Override public int y1() { return y1; }
    @Override public float scale() { return scale; }
    @Override public Matrix3x2fc pose() { return new Matrix3x2f(pose); }
    @Override public @Nullable ScreenRectangle scissorArea() { return scissorArea; }
    @Override public @Nullable ScreenRectangle bounds() { return bounds; }
    public Quaternionf cameraRotation() { return new Quaternionf(cameraRotation); }
    public float offsetX() { return (anchorX - (x0 + x1) * 0.5f) / scale; }
    public float offsetY() { return (anchorY - (y0 + y1) * 0.5f) / scale; }

    public sealed interface Entry permits EntityEntry, BlockEntry {
        Matrix4f transform();
        void submit(EntityRenderDispatcher dispatcher, CameraRenderState camera,
                    PoseStack pose, SubmitNodeCollector nodes);
    }

    public record EntityEntry(EntityRenderState state, Matrix4f transform) implements Entry {
        public EntityEntry {
            transform = new Matrix4f(transform);
        }

        @Override public Matrix4f transform() { return new Matrix4f(transform); }

        @Override
        public void submit(EntityRenderDispatcher dispatcher, CameraRenderState camera,
                           PoseStack pose, SubmitNodeCollector nodes) {
            dispatcher.submit(state, camera, 0, 0, 0, pose, nodes);
        }
    }

    public record BlockEntry(BlockModelRenderState state, Matrix4f transform) implements Entry {
        public BlockEntry {
            transform = new Matrix4f(transform);
        }

        @Override public Matrix4f transform() { return new Matrix4f(transform); }

        @Override
        public void submit(EntityRenderDispatcher dispatcher, CameraRenderState camera,
                           PoseStack pose, SubmitNodeCollector nodes) {
            state.submit(pose, nodes, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
        }
    }
}
