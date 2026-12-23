package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.capability.VehicleCapability;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.wheel.WheelCamera;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewOptions;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.util.Color;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.geckolib3.util.EModelRenderCycle;
import com.elfmcys.yesstevemodel.geckolib3.util.IRenderCycle;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.elfmcys.yesstevemodel.api.client.RenderLivingBridge;
import com.elfmcys.yesstevemodel.compat.firstperson.FirstPersonHeadVisibility;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCapture;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import java.util.ArrayList;
import java.util.List;

public abstract class GeoReplacedEntityRenderer<TEntity extends LivingEntity, T extends LivingAnimatable<TEntity>>
        extends LivingEntityRenderer<TEntity, YsmLivingRenderState, PlayerModel> implements IGeoRenderer<T> {
    public final List<GeoLayerRenderer<T>> layerRenderers = new ArrayList<>();
    private IRenderCycle cycle = EModelRenderCycle.INITIAL;

    protected GeoReplacedEntityRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true), 0.5f);
    }

    protected abstract @Nullable T getAnimatable(TEntity entity);

    @Override
    public YsmLivingRenderState createRenderState() {
        return new YsmLivingRenderState(this);
    }

    public YsmLivingRenderState createPreviewState(TEntity entity, float partialTick, PreviewOptions preview) {
        return createPreviewState(entity, partialTick, preview, false);
    }

    public YsmLivingRenderState createInventoryPreviewState(TEntity entity, float partialTick, PreviewOptions preview) {
        return createPreviewState(entity, partialTick, preview, true);
    }

    private YsmLivingRenderState createPreviewState(TEntity entity, float partialTick, PreviewOptions preview,
                                                   boolean normalizeScale) {
        return PreviewContext.with(entity, preview, () -> {
            YsmLivingRenderState state = createRenderState();
            T animatable = getAnimatable(entity);
            if (animatable == null) {
                extractBaseState(entity, state, partialTick);
                applyPreview(state, preview);
                if (normalizeScale) normalizePreviewScale(state);
                cancelExtraction(state);
            } else {
                animatable.tickModel();
                extractAnimatableState(animatable, state, partialTick, null, preview, normalizeScale);
            }
            return state;
        });
    }

    @Override
    public void extractRenderState(TEntity entity, YsmLivingRenderState state, float partialTick) {
        T animatable = getAnimatable(entity);
        if (animatable == null) {
            extractBaseState(entity, state, partialTick);
            cancelExtraction(state);
            return;
        }
        extractAnimatable(animatable, state, partialTick, null);
    }

    public final void extractAnimatable(T animatable, YsmLivingRenderState state, float partialTick,
                                        @Nullable Identifier textureOverride) {
        extractAnimatable(animatable, state, partialTick, textureOverride, null);
    }

    public void extractAnimatable(T animatable, YsmLivingRenderState state, float partialTick,
                                  @Nullable Identifier textureOverride, @Nullable PreviewOptions preview) {
        PreviewContext.with(animatable.getEntity(), preview, () -> {
            extractAnimatableState(animatable, state, partialTick, textureOverride, preview, false);
            return null;
        });
    }

    private void extractAnimatableState(T animatable, YsmLivingRenderState state, float partialTick,
                                        @Nullable Identifier textureOverride, @Nullable PreviewOptions preview,
                                        boolean normalizeScale) {
        if (animatable instanceof PlayerPreviewEntity player && !player.preparePreviewLevel()) {
            cancelExtraction(state);
            return;
        }
        TEntity entity = animatable.getEntity();
        extractBaseState(entity, state, partialTick);
        state.fireRenderEvents = preview == null && !ModelPreviewRenderer.isPreview() && !ModelPreviewRenderer.isExtraPlayer();
        state.disableCulling = preview != null || RealCameraCapture.isCapturing(entity) || IrisCompat.isRenderingShadowPass();
        boolean livePose = preview == null || !preview.overridesPose();
        if (preview != null) applyPreview(state, preview);
        if (normalizeScale) normalizePreviewScale(state);
        var heldLook = state.fireRenderEvents && !state.disableCulling ? WheelCamera.heldLook(entity, partialTick) : null;
        boolean firstPerson = ModelPreviewRenderer.isFirstPersonOnRenderThread();
        boolean worldPose = state.fireRenderEvents && !state.disableCulling && !firstPerson
                && heldLook == null && textureOverride == null;
        AnimationEvent<?> event = worldPose ? animatable.processWorldAnimation(partialTick)
                : animatable.processAnimationImpl(partialTick, firstPerson, livePose ? heldLook : data -> {
                    data.lerpBodyRot = preview.bodyYaw();
                    data.rawNetHeadYaw = preview.headYaw() - preview.bodyYaw();
                    data.netHeadYaw = -Math.clamp(Mth.wrapDegrees(data.rawNetHeadYaw), -85.0f, 85.0f);
                    data.rawHeadPitch = preview.pitch();
                    data.headPitch = -preview.pitch();
                });
        if (event == null || !animatable.isRenderShapeReady()) return;
        EntityModelData data = event.getModelData();
        state.bodyRot = data.lerpBodyRot;
        state.yRot = data.rawNetHeadYaw;
        state.xRot = data.rawHeadPitch;
        state.ageInTicks = data.lerpedAge;
        state.walkAnimationPos = event.getLimbSwing();
        state.walkAnimationSpeed = event.getLimbSwingAmount();
        // YSM owns death/spin animation; never temporarily mutate the live entity.
        state.deathTime = 0;
        state.isAutoSpinAttack = false;
        if (livePose && heldLook == null && entity.onClimbable()) {
            entity.getLastClimbablePos().flatMap(pos -> entity.level().getBlockState(pos)
                    .getOptionalValue(HorizontalDirectionalBlock.FACING))
                    .ifPresent(facing -> state.bodyRot = facing.getOpposite().get2DDataValue() * 90);
        }
        PoseStack local = new PoseStack();
        if (livePose && !GeneralConfig.DISABLE_VEHICLE_MODEL.get()) {
            ModelPreviewRenderer.renderVehicleModel(entity, local, partialTick);
        }
        if (state.pose == Pose.SLEEPING && state.bedOrientation != null) {
            float eye = state.eyeHeight - 0.1f;
            local.translate(-state.bedOrientation.getStepX() * eye, 0, -state.bedOrientation.getStepZ() * eye);
        }
        local.scale(state.scale, state.scale, state.scale);
        setupRotations(state, local, state.bodyRot, state.scale);
        if (livePose && entity.getVehicle() != null) {
            VehicleCapability.get(entity.getVehicle()).ifPresent(cap -> {
                Vector3f offset = cap.getExpressionOffset();
                if (offset != null) local.rotate(new Quaternionf().rotateZYX(offset.z, 0, offset.x).invert());
            });
        }
        preRenderCallback(entity, local, partialTick);
        local.translate(0, 0.01f, 0);
        setCurrentModelRenderCycle(EModelRenderCycle.INITIAL);
        renderEarly(animatable, local, partialTick);
        AnimatedGeoModel model = animatable.getCurrentModel();
        state.texture = textureOverride == null ? animatable.getTextureLocation() : textureOverride;
        int textureIndex = textureOverride == null ? animatable.getTextureIndex() : 0;
        boolean translucent = model.getGeoModel().isTranslucentTexture(textureIndex);
        state.renderType = getRenderType(state.texture, !state.isInvisible && !state.isInvisibleToPlayer,
                state.appearsGlowing(), translucent);
        state.layersFirst = animatable.isRenderLayersFirst();
        Color color = getRenderColor(animatable, partialTick);
        prepareEntityEffects(animatable, state, partialTick);
        try (FirstPersonHeadVisibility ignored = FirstPersonHeadVisibility.hide(animatable, model, preview != null)) {
            if (state.renderType != null) state.mesh = extractMesh(model, animatable, local, 0,
                    state.lightCoords, getOverlayCoords(state, getWhiteOverlayProgress(state)),
                    color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f, color.getAlpha() / 255f,
                    textureOverride == null && translucent && animatable.isModelReady() ? textureIndex : -1);
            if (!entity.isSpectator() && (preview == null || !preview.hideEquipment())) {
                List<LayerSnapshot> layers = new ArrayList<>();
                extractLayers(animatable, state, local, partialTick, layers);
                state.layers = List.copyOf(layers);
            }
        }
    }

    private static void applyPreview(YsmLivingRenderState state, PreviewOptions preview) {
        state.fireRenderEvents = false;
        state.disableCulling = true;
        state.lightCoords = preview.packedLight();
        if (preview.overridesPose()) {
            state.bodyRot = preview.bodyYaw();
            state.yRot = preview.headYaw() - preview.bodyYaw();
            state.xRot = preview.pitch();
            state.pose = preview.pose();
            state.isCrouching = preview.pose() == Pose.CROUCHING;
            state.isVisuallySwimming = preview.pose() == Pose.SWIMMING;
            state.bedOrientation = null;
        }
        state.isInvisible = false;
        state.isInvisibleToPlayer = false;
        clearDecorations(state);
    }

    private static void normalizePreviewScale(YsmLivingRenderState state) {
        // GUI bounds and the frozen mesh must use the same unscaled entity size.
        state.boundingBoxWidth /= state.scale;
        state.boundingBoxHeight /= state.scale;
        state.scale = 1;
    }

    private static void cancelExtraction(YsmLivingRenderState state) {
        state.cancelled = true;
        state.fireRenderEvents = false;
        state.mesh = null;
        state.renderType = null;
        state.layers = List.of();
        state.switchEffect = null;
        state.switchWhiteFlash = 0.0f;
        clearDecorations(state);
    }

    private static void clearDecorations(YsmLivingRenderState state) {
        state.nameTag = null;
        state.scoreText = null;
        state.leashStates = null;
        state.displayFireAnimation = false;
        state.outlineColor = 0;
        state.shadowPieces.clear();
        state.shadowRadius = 0;
    }

    protected final void extractBaseState(TEntity entity, YsmLivingRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        HumanoidMobRenderer.extractHumanoidRenderState(entity, state, partialTick, itemModelResolver);
        state.partialTick = partialTick;
        state.mesh = null;
        state.renderType = null;
        state.layers = List.of();
        state.cancelled = false;
        state.switchEffect = null;
        state.switchWhiteFlash = 0.0f;
    }

    @Override
    protected float getShadowRadius(YsmLivingRenderState state) {
        return state.cancelled || state.disableCulling ? 0 : super.getShadowRadius(state);
    }

    protected void extractLayers(T animatable, YsmLivingRenderState state, PoseStack localPose,
                                 float partialTick, List<LayerSnapshot> output) {
        for (GeoLayerRenderer<T> layer : layerRenderers) layer.extract(animatable, state, localPose, partialTick, output);
    }

    @Override
    public void submit(YsmLivingRenderState state, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
        if (state.cancelled || state.fireRenderEvents && RenderLivingBridge.firePre(state, this, state.partialTick, pose, nodes)) return;
        if (state.mesh != null && state.renderType != null) {
            // Equipment can use several ordered passes, including glint and trim.
            JavaModelRenderer.submitPreparedMesh(nodes.order(state.layersFirst ? Integer.MAX_VALUE : -1), pose,
                    camera.projectionMatrix, state.mesh, state.renderType, state.disableCulling, state.outlineColor);
        }
        for (LayerSnapshot layer : state.layers) layer.submit(pose, nodes, state.lightCoords, state.outlineColor);
        submitWorldEffects(state, pose, nodes, camera);
        // LivingEntityRenderer.submit would submit a second, vanilla player model.
        if (state.leashStates != null) for (var leash : state.leashStates) nodes.submitLeash(pose, leash);
        submitNameDisplay(state, pose, nodes, camera);
        if (state.fireRenderEvents) RenderLivingBridge.firePost(state, this, state.partialTick, pose, nodes);
    }

    /** Hook called before mesh extraction so subclasses can set per-entity effect state (e.g. white flash). */
    protected void prepareEntityEffects(T animatable, YsmLivingRenderState state, float partialTick) {
    }

    /** World-space effects owned by a concrete renderer, submitted with the character before its name. */
    protected void submitWorldEffects(YsmLivingRenderState state, PoseStack pose,
                                      SubmitNodeCollector nodes, CameraRenderState camera) {
    }

    @Override
    public Identifier getTextureLocation(YsmLivingRenderState state) {
        return state.texture;
    }

    public void preRenderCallback(TEntity entity, PoseStack localPose, float partialTick) {
    }

    @Override
    protected boolean shouldShowName(TEntity entity, double distanceSq) {
        double distance = entity.isDiscrete() ? 32 : 64;
        return distanceSq < distance * distance && entity == entityRenderDispatcher.crosshairPickEntity
                && entity.hasCustomName() && !Minecraft.getInstance().gui.hud.isHidden();
    }

    public final boolean addLayerRenderer(GeoLayerRenderer<T> layer) {
        return layerRenderers.add(layer);
    }

    @Override
    public IRenderCycle getCurrentModelRenderCycle() { return cycle; }

    @Override
    public void setCurrentModelRenderCycle(IRenderCycle cycle) { this.cycle = cycle; }
}
