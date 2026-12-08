package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.audio.*;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.client.animation.molang.MolangEventDispatcher;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.client.animation.molang.PhysicsManager;
import com.elfmcys.yesstevemodel.client.animation.molang.MolangWatchRegistry;
import com.elfmcys.yesstevemodel.client.renderer.AnimationDebugOverlay;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.AnimationProcessor;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.util.*;
import com.elfmcys.yesstevemodel.util.log.ChatLogger;
import com.elfmcys.yesstevemodel.util.log.ILogger;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCompat;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

public abstract class GeoEntity<T extends Entity> extends AnimatableEntity<T> {
    private String modelId;

    private ModelAssembly modelAssembly;

    private ModelWrapper renderShape;

    private boolean loaded;

    private int updateTicks;

    @Nullable
    private PhysicsManager bones;

    @Nullable
    private MolangWatchRegistry boneLookup;

    @Nullable
    private List<IValue> renderLayers;

    @Nullable
    private CompletableFuture<AnimationEvent<?>> modelFuture;

    private @Nullable WorldPose worldPose;
    private boolean asyncPoseReusable;
    private long poseSamples;
    private long lastRenderedFrame;
    private boolean reusableWorldPose;
    private boolean independentPoseSampling;
    private volatile boolean poseResamplingUnsafe;
    private boolean safelyOffscreen;
    private float lastPoseSample = Float.NEGATIVE_INFINITY;

    @Nullable
    public abstract GeoEntity.ModelWrapper buildRenderShape(ModelAssembly modelAssembly, boolean isDefault);

    public abstract GeoModel getAnimationProcessor();

    public GeoEntity(T t, boolean registerWithCache) {
        super(t);
        this.modelId = "default";
        if (registerWithCache) {
            EntityRenderCache.register(this);
        }
    }

    @Override
    public PhysicsManager getPhysicsManager() {
        if (ModelPreviewRenderer.isFirstPerson() || ModelPreviewRenderer.isExtraPlayer()) {
            return this.physicsManager;
        }
        if (this.bones == null) {
            this.bones = new PhysicsManager();
        }
        return this.bones;
    }

    @Nullable
    public List<IValue> getRenderLayers() {
        return this.renderLayers;
    }

    public void setBoneLookup(@Nullable MolangWatchRegistry watchRegistry) {
        this.boneLookup = watchRegistry;
        if (watchRegistry != null) this.poseResamplingUnsafe = true;
    }

    @Override
    public void setupAnim(float seekTime, boolean isFirstPerson) {
        super.setupAnim(seekTime, isFirstPerson);
        if (this.boneLookup != null) {
            AnimationProcessor<T> processor = getEvaluationContext();
            processor.execute(evaluator -> {
                this.boneLookup.evauatePreAnimation(evaluator);
                return null;
            }, false, true, null);
            processor.execute(it -> {
                this.boneLookup.evaluatePostAnimation(it);
                return null;
            }, false, false, null);
        }
    }

    public void tickModel() {
        // Preview dummies do not receive world ticks, but their texture uploads complete asynchronously.
        if (this instanceof IPreviewAnimatable || this.updateTicks != this.entity.tickCount) {
            refreshModel();
            this.updateTicks = this.entity.tickCount;
        }
    }

    public final ModelAssembly getModelAssembly() {
        return this.modelAssembly;
    }

    public final void setModelId(String str) {
        this.modelId = str;
        refreshModel();
    }

    private void refreshModel() {
        // Model replacement must not race the preceding frame's animation work.
        awaitAsyncResult();
        if (ClientModelBlacklist.isDisabled(this.modelId)) {
            if (this.modelAssembly != null || this.renderShape != null) clearModel();
            return;
        }
        boolean allowDeferredMolang = allowsDeferredMolang();
        var available = allowDeferredMolang ? ClientModelManager.getModelContext(this.modelId)
                : ClientModelManager.getFullModelContext(this.modelId);
        boolean needsFullPreview = !allowDeferredMolang && available.isEmpty() && !"default".equals(this.modelId);
        if (!(this instanceof IPreviewAnimatable) || needsFullPreview) {
            ClientModelManager.requestUsedModel(this.modelId,
                    this instanceof PlayerCapability && this.entity == net.minecraft.client.Minecraft.getInstance().player,
                    this instanceof CustomPlayerEntity player ? player.currentTextureName : null);
        }
        available.ifPresentOrElse(assembly -> {
            if (this.renderShape == null || this.renderShape.isDefault || assembly != this.renderShape.context) {
                this.renderShape = buildRenderShape(assembly, false);
            }
        }, () -> {
            ModelAssembly modelAssembly = ClientModelManager.getLocalModelContext();
            if (modelAssembly == null || ClientModelBlacklist.isDisabled("default")) {
                this.renderShape = null;
            } else if (this.renderShape == null || !this.renderShape.isDefault || modelAssembly != this.renderShape.context) {
                this.renderShape = buildRenderShape(modelAssembly, true);
            }
        });
        if (this.renderShape != null) {
            if ((this.renderShape.context != this.modelAssembly || this.renderShape.isDefault != this.loaded) && this.renderShape.isValid()) {
                this.modelAssembly = this.renderShape.context;
                this.loaded = this.renderShape.isDefault;
                onModelLoaded(this.modelAssembly);
                initAnimationControllers(getAnimationProcessor(), this.modelAssembly.getExpressionCache().getEvents());
                return;
            }
            return;
        }
        if (this.modelAssembly != null) {
            clearModel();
        }
    }

    protected boolean allowsDeferredMolang() {
        return false;
    }

    public final ModelWrapper getRenderShape() {
        return this.renderShape;
    }

    public void onModelLoaded(ModelAssembly modelAssembly) {
        this.renderShape.audioProvider = AudioStreamCache.getOrCreateProvider(modelAssembly);
        this.renderLayers = modelAssembly.getExpressionCache().getEvents().get(MolangEventDispatcher.DEFER);
    }

    public void clearModel() {
        awaitAsyncResult();
        this.modelAssembly = null;
        this.renderLayers = null;
        this.renderShape = null;
        this.loaded = false;
        reset();
    }

    @Override
    public void reset() {
        if (this.modelFuture != null) awaitAsyncResult();
        super.reset();
        this.worldPose = null;
        this.bones = null;
        this.updateTicks = 0;
        this.reusableWorldPose = false;
        this.independentPoseSampling = false;
        this.poseResamplingUnsafe = false;
        this.safelyOffscreen = false;
        this.lastPoseSample = Float.NEGATIVE_INFINITY;
        this.lastRenderedFrame = EntityRenderCache.frameIndex();
    }

    public void resetModel() {
        this.modelId = "default";
        this.modelInitialized = false;
        clearModel();
    }

    public final String getModelId() {
        return this.modelId;
    }

    public boolean isModelReady() {
        return isRenderShapeReady() && !this.renderShape.isDefault;
    }

    public final boolean isRenderShapeReady() {
        return !ClientModelBlacklist.isDisabled(this.modelId)
                && this.renderShape != null && (!this.renderShape.isDefault || !ClientModelBlacklist.isDisabled("default"))
                && this.renderShape.context == this.modelAssembly && this.renderShape.isValid();
    }

    @Override
    public boolean shouldSkipAnimation(AnimationEvent<?> event) {
        return event.isFirstPerson() || IrisCompat.isRenderingShadowPass();
    }

    @Override
    @Nullable
    public final IValue resolveExpression(String str) {
        return getModelAssembly().getExpressionCache().getFunctions().get(str);
    }

    @Override
    public Optional<IAudioStreamFactory> getAudioStreamFactory(String str) {
        AudioTrackData trackData;
        if (this.renderShape.audioProvider != null && (trackData = getModelAssembly().getExpressionCache().getSoundEffects().get(str)) != null && trackData.getData() != null && trackData.getCodec() != AudioCodec.UNDEFINED) {
            IAudioStreamProvider streamProvider = this.renderShape.audioProvider;
            return Optional.of(() -> {
                return streamProvider.createAudioStream(trackData);
            });
        }
        return Optional.empty();
    }

    @Override
    public ILogger getLogger() {
        if (AnimationDebugOverlay.isDebugActive()) {
            return ChatLogger.INSTANCE;
        }
        return null;
    }

    public void submitAsyncUpdate(float partialTick) {
        prepareAsyncUpdate();
        try {
            YSMThreadPool.submit(() -> runAsyncUpdate(partialTick));
        } catch (RuntimeException rejected) {
            runAsyncUpdate(partialTick);
        }
    }

    /** Prepare one completion signal before a frame batch is submitted. */
    void prepareAsyncUpdate() {
        RenderSystem.assertOnRenderThread();
        awaitAsyncResult();
        this.worldPose = null;
        this.asyncPoseReusable = false;
        this.modelFuture = new CompletableFuture<>();
    }

    void finishWorldFrame() {
        this.worldPose = null;
        awaitAsyncResult();
    }

    void updateFrameVisibility(long frame, @Nullable Frustum frustum) {
        this.safelyOffscreen = false;
        this.reusableWorldPose = false;
        this.independentPoseSampling = false;
        if (!(this instanceof CustomPlayerEntity playerModel) || requiresFullRateAnimation()
                || this.modelAssembly == null
                || this.poseResamplingUnsafe || this.boneLookup != null
                || !this.physicsManager.isEmpty() || this.bones != null && !this.bones.isEmpty()) return;
        var modelPose = OffscreenPosePolicy.modelPose(this.modelAssembly);
        if (!modelPose.reusable() || !getEvaluationContext().supportsPoseResampling()) return;
        this.reusableWorldPose = true;
        double radius = modelPose.offscreenRadius();
        if (!Double.isFinite(radius)) return;
        this.independentPoseSampling = true;
        if (GeneralConfig.OFFSCREEN_ANIMATION_THROTTLE == null || !GeneralConfig.OFFSCREEN_ANIMATION_THROTTLE.get()
                || frustum == null || frame - this.lastRenderedFrame <= 2
                || IrisCompat.isShaderPackInUse() || IrisCompat.isRenderingShadowPass()
                || RealCameraCompat.isLoaded() || ModelPreviewRenderer.isPreview() || ModelPreviewRenderer.isExtraPlayer()) return;
        var player = playerModel.getEntity();
        if (player == Minecraft.getInstance().getCameraEntity() || player.getPose() != Pose.STANDING
                || player.isPassenger() || player.isVehicle() || player.getShoulderParrotLeft().isPresent()
                || player.getShoulderParrotRight().isPresent()) return;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!player.getItemBySlot(slot).isEmpty()) return;
        }
        double scale = Math.abs((double) player.getScale())
                * Math.max(Math.abs((double) getWidthScale()), Math.abs((double) getHeightScale()));
        // Include renderer translation, entity orientation and both ends of interpolation.
        radius = radius * scale + 0.01 * Math.abs((double) player.getScale()) + Math.abs(player.getBbHeight()) + 2.0;
        if (!Double.isFinite(radius) || radius <= 0.0 || !Double.isFinite(player.getX())
                || !Double.isFinite(player.getY()) || !Double.isFinite(player.getZ())
                || !Double.isFinite(player.xo) || !Double.isFinite(player.yo) || !Double.isFinite(player.zo)) return;
        AABB bounds = new AABB(Math.min(player.xo, player.getX()) - radius,
                Math.min(player.yo, player.getY()) - radius, Math.min(player.zo, player.getZ()) - radius,
                Math.max(player.xo, player.getX()) + radius, Math.max(player.yo, player.getY()) + radius,
                Math.max(player.zo, player.getZ()) + radius);
        this.safelyOffscreen = !frustum.isVisible(bounds);
    }

    @Override
    protected boolean canSamplePoseIndependently() {
        return this.independentPoseSampling && !this.poseResamplingUnsafe;
    }

    @Override
    protected boolean shouldSampleIndependentPose(float currentTick) {
        return !this.safelyOffscreen || currentTick < this.lastPoseSample
                || currentTick - this.lastPoseSample >= 2.0f;
    }

    @Override
    protected void onPoseSampled(float currentTick) {
        this.lastPoseSample = currentTick;
        this.poseSamples++;
    }

    @Override
    public void executeExpression(IValue value, boolean isClientPlayer, boolean executeBeforeAnimation,
                                  @Nullable Consumer<String> callback) {
        // External expressions may alter bones, physics, random state or shared variables.
        this.poseResamplingUnsafe = true;
        super.executeExpression(value, isClientPlayer, executeBeforeAnimation, callback);
    }

    /** Called exactly once by the owning frame batch; failures cannot strand its peers. */
    void runAsyncUpdate(float partialTick) {
        CompletableFuture<AnimationEvent<?>> completion = this.modelFuture;
        try {
            long samplesBefore = this.poseSamples;
            float previousTick = this.lastTick;
            boolean alreadyAdvanced = this.hasUpdatedThisTick;
            AnimationEvent<?> event = super.processAnimationImpl(partialTick, true, null);
            boolean advanced = this.hasUpdatedThisTick && (!alreadyAdvanced || previousTick != this.lastTick);
            // A controller update can change transitions. Share only the worker's pose-only sample.
            this.asyncPoseReusable = this.poseSamples != samplesBefore && !advanced && canReuseWorldPose();
            completion.complete(event);
        } catch (Throwable failure) {
            completion.completeExceptionally(failure);
        }
    }

    @Override
    @Nullable
    public AnimationEvent<?> processAnimationImpl(float partialTick, boolean isFirstPerson) {
        return processAnimationImpl(partialTick, isFirstPerson, null);
    }

    @Override
    @Nullable
    public AnimationEvent<?> processAnimationImpl(float partialTick, boolean isFirstPerson,
                                                 @Nullable Consumer<EntityModelData> overrides) {
        RenderSystem.assertOnRenderThread();
        this.worldPose = null;
        boolean hadAsyncUpdate = this.modelFuture != null;
        AnimationEvent<?> event = awaitAsyncResult();
        this.lastRenderedFrame = EntityRenderCache.frameIndex();
        this.safelyOffscreen = false;
        if (overrides == null && isFirstPerson && hadAsyncUpdate) {
            if (!canSamplePoseIndependently() || this.lastPoseSample >= getSeekTime()) return event;
            // A render callback or camera change can invalidate a conservative earlier
            // visibility result. Always build today's pose before any vertices are used.
        }
        return super.processAnimationImpl(partialTick, isFirstPerson, overrides);
    }

    @Nullable
    public AnimationEvent<?> processWorldAnimation(float partialTick) {
        RenderSystem.assertOnRenderThread();
        if (!EntityRenderCache.isExtracting() || !canReuseWorldPose()
                || !(this.entity instanceof LivingEntity living) || living.isPassenger()
                || IrisCompat.isShaderPackInUse() || RealCameraCompat.isLoaded()) {
            return processAnimationImpl(partialTick, false, null);
        }

        long frame = EntityRenderCache.frameIndex();
        AnimatedGeoModel model = getCurrentModel();
        WorldPose existing = this.worldPose;
        if (existing != null && existing.frame() == frame && existing.model() == model
                && matchesWorldSample(existing.event(), living, partialTick)) {
            return existing.event();
        }

        this.worldPose = null;
        AnimationEvent<?> event = awaitAsyncResult();
        this.lastRenderedFrame = frame;
        this.safelyOffscreen = false;
        if (event != null && this.asyncPoseReusable && canReuseWorldPose()
                && matchesWorldSample(event, living, partialTick)) {
            event = event.asWorldPose();
            // The ordinary draw has consumed a pose-only sample for the next worker update.
            this.wasAnimationActiveLastTick = true;
        } else {
            event = super.processAnimationImpl(partialTick, false, null);
        }
        if (event != null && model == getCurrentModel() && canReuseWorldPose()) {
            this.worldPose = new WorldPose(frame, model, event);
        }
        return event;
    }

    private boolean canReuseWorldPose() {
        return this.reusableWorldPose && !this.poseResamplingUnsafe;
    }

    private static boolean matchesWorldSample(AnimationEvent<?> event, LivingEntity entity, float partialTick) {
        if (event.getPartialTick() != partialTick || event.getTickCount() != entity.tickCount) return false;
        float frameTime = partialTick != 1.0f ? partialTick
                : Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        if (event.getFrameTime() != frameTime) return false;
        EntityModelData data = event.getModelData();
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot);
        boolean child = entity.isBaby();
        float limbSwing = entity.isAlive() ? entity.walkAnimation.position(partialTick) : 0.0f;
        float limbSwingAmount = entity.isAlive() ? entity.walkAnimation.speed(partialTick) : 0.0f;
        return !data.isSitting && data.isChild == child && data.lerpBodyRot == bodyYaw
                && data.rawNetHeadYaw == headYaw - bodyYaw
                && data.rawHeadPitch == Mth.lerp(partialTick, entity.xRotO, entity.getXRot())
                && event.getLimbSwing() == (child ? limbSwing * 3.0f : limbSwing)
                && event.getLimbSwingAmount() == limbSwingAmount;
    }

    private record WorldPose(long frame, AnimatedGeoModel model, AnimationEvent<?> event) {}

    public AnimationEvent<?> awaitAsyncResult() {
        CompletableFuture<AnimationEvent<?>> completion = this.modelFuture;
        if (completion != null) {
            try {
                // join preserves interruption without letting the render thread mutate
                // bones while an interrupted get() would leave the worker running.
                return completion.join();
            } catch (CompletionException failure) {
                failure.getCause().printStackTrace();
            } finally {
                this.modelFuture = null;
            }
        }
        return null;
    }

    public boolean supportsAsync() {
        return true;
    }

    public static class ModelWrapper {

        public final ModelAssembly context;

        public final boolean isDefault;

        @Nullable
        public IAudioStreamProvider audioProvider;

        public ModelWrapper(ModelAssembly modelAssembly, boolean isDefault) {
            this.context = modelAssembly;
            this.isDefault = isDefault;
        }

        public boolean isValid() {
            return true;
        }
    }
}
