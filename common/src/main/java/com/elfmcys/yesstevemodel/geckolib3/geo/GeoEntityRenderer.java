package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.renderer.CustomVehicleRenderer;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewOptions;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmEntityRenderState;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.util.EModelRenderCycle;
import com.elfmcys.yesstevemodel.geckolib3.util.IRenderCycle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCapture;

import java.util.ArrayList;
import java.util.List;

/** Resolves live animation only during extraction, before native deferred submission. */
public abstract class GeoEntityRenderer<TEntity extends Entity, T extends AnimatableEntity<TEntity>>
        extends EntityRenderer<TEntity, YsmEntityRenderState> implements IGeoRenderer<T> {
    private IRenderCycle cycle = EModelRenderCycle.INITIAL;

    protected GeoEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    protected abstract @Nullable T getAnimatable(TEntity entity);

    @Override
    public YsmEntityRenderState createRenderState() {
        return new YsmEntityRenderState(this);
    }

    public YsmEntityRenderState createPreviewState(TEntity entity, float partialTick, PreviewOptions preview) {
        return PreviewContext.with(entity, preview, () -> {
            YsmEntityRenderState state = createRenderState();
            T animatable = getAnimatable(entity);
            if (animatable == null) {
                super.extractRenderState(entity, state, partialTick);
                applyPreview(state, preview);
            } else {
                extractAnimatable(animatable, state, partialTick, preview);
            }
            return state;
        });
    }

    @Override
    public void extractRenderState(TEntity entity, YsmEntityRenderState state, float partialTick) {
        T animatable = getAnimatable(entity);
        if (animatable == null) {
            super.extractRenderState(entity, state, partialTick);
            state.mesh = null;
            state.renderType = null;
            state.layers = List.of();
            return;
        }
        extractAnimatable(animatable, state, partialTick, null);
    }

    public void extractAnimatable(T animatable, YsmEntityRenderState state, float partialTick,
                                  @Nullable PreviewOptions preview) {
        PreviewContext.with(animatable.getEntity(), preview, () -> {
            extractAnimatableState(animatable, state, partialTick, preview);
            return null;
        });
    }

    private void extractAnimatableState(T animatable, YsmEntityRenderState state, float partialTick,
                                        @Nullable PreviewOptions preview) {
        TEntity entity = animatable.getEntity();
        super.extractRenderState(entity, state, partialTick);
        state.mesh = null;
        state.renderType = null;
        state.layers = List.of();
        state.disableCulling = preview != null || RealCameraCapture.isCapturing(entity) || IrisCompat.isRenderingShadowPass();
        if (preview != null) applyPreview(state, preview);
        if (animatable.processAnimation(partialTick) == null) return;
        var model = animatable.getCurrentModel();
        if (model == null) return;
        var client = Minecraft.getInstance();
        boolean visible = preview != null || client.player != null && !entity.isInvisibleTo(client.player);
        int textureIndex = animatable.getTextureIndex();
        boolean translucent = model.getGeoModel().isTranslucentTexture(textureIndex);
        state.renderType = getRenderType(animatable.getTextureLocation(), visible, state.appearsGlowing(), translucent);
        PoseStack local = new PoseStack();
        if ((preview == null || !preview.overridesPose()) && !GeneralConfig.DISABLE_VEHICLE_MODEL.get()) {
            ModelPreviewRenderer.renderVehicleModel(entity, local, partialTick);
        }
        setupModelPose(entity, local, partialTick, preview);
        setCurrentModelRenderCycle(EModelRenderCycle.INITIAL);
        renderEarly(animatable, local, partialTick);
        var color = getRenderColor(animatable, partialTick);
        if (state.renderType != null) state.mesh = extractMesh(model, animatable, local, 0,
                state.lightCoords, OverlayTexture.NO_OVERLAY, color.getRed() / 255f,
                color.getGreen() / 255f, color.getBlue() / 255f, color.getAlpha() / 255f,
                animatable.isModelReady() && translucent ? textureIndex : -1);
        List<LayerSnapshot> layers = new ArrayList<>();
        extractLayers(entity, partialTick, layers);
        state.layers = List.copyOf(layers);
    }

    private static void applyPreview(YsmEntityRenderState state, PreviewOptions preview) {
        state.disableCulling = true;
        state.lightCoords = preview.packedLight();
        state.nameTag = null;
        state.scoreText = null;
        state.leashStates = null;
        state.displayFireAnimation = false;
        state.isInvisible = false;
        state.outlineColor = 0;
        state.shadowPieces.clear();
        state.shadowRadius = 0;
    }

    protected void setupModelPose(TEntity entity, PoseStack pose, float partialTick, @Nullable PreviewOptions preview) {
        float yaw = preview == null || !preview.overridesPose() ? CustomVehicleRenderer.getBodyRotation(entity,
                Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot()), partialTick) : preview.bodyYaw();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
    }

    protected void extractLayers(TEntity entity, float partialTick, List<LayerSnapshot> output) {
    }

    @Override
    public void submit(YsmEntityRenderState state, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
        if (state.mesh != null && state.renderType != null) {
            JavaModelRenderer.submitPreparedMesh(nodes.order(-1), pose, camera.projectionMatrix,
                    state.mesh, state.renderType, state.disableCulling, state.outlineColor);
        }
        for (LayerSnapshot layer : state.layers) layer.submit(pose, nodes, state.lightCoords, state.outlineColor);
        super.submit(state, pose, nodes, camera);
    }

    @Override
    public IRenderCycle getCurrentModelRenderCycle() { return cycle; }

    @Override
    public void setCurrentModelRenderCycle(IRenderCycle cycle) { this.cycle = cycle; }
}
