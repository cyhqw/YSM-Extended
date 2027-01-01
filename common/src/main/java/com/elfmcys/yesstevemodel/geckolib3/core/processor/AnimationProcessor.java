package com.elfmcys.yesstevemodel.geckolib3.core.processor;

import com.elfmcys.yesstevemodel.audio.AudioPlayerManager;
import com.elfmcys.yesstevemodel.geckolib3.core.manager.AnimationData;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.storage.IForeignVariableStorage;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.storage.VariableStorage;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.BoneTopLevelSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.IndexedBoneSnapshots;
import com.elfmcys.yesstevemodel.geckolib3.core.util.EulerNlerpScratch;
import com.elfmcys.yesstevemodel.geckolib3.core.util.MathUtil;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.BoneTransformProvider;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.util.TransitionVector3f;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.molang.runtime.Struct;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

public class AnimationProcessor<TEntity extends Entity> {

    private static final int ROAMING_STRUCT_NAME = StringPool.computeIfAbsent("roaming");

    private final AnimatableEntity<TEntity> animatable;

    private IndexedBoneSnapshots bones = IndexedBoneSnapshots.EMPTY;

    public int getBoneCount() { return this.bones.size(); }

    private Object2ReferenceMap<String, List<IValue>> initExpressions = Object2ReferenceMaps.emptyMap();

    private final ReferenceArrayList<BoneTopLevelSnapshot> modelRendererList = new ReferenceArrayList<>();

    private final VariableStorage animationStorage = new VariableStorage();

    private final AudioPlayerManager audioPlayerManager = new AudioPlayerManager();

    private final RandomSource random = new XoroshiroRandomSource(RandomSupport.generateUniqueSeed());

    private final ConcurrentLinkedQueue<PendingExpression> pendingExpressions = new ConcurrentLinkedQueue<>();
    private @Nullable PendingExpression playerUpdate;
    private @Nullable PendingExpression directUpdate;

    private float lastAudioTickTime = 0.0f;

    private boolean needsInit = false;

    // tickAnimation 给每帧 forEachTransform 复用同一个 Consumer
    private final Consumer<BoneTransformProvider> transformConsumer = this::applyTransform;
    private ExpressionEvaluator<AnimationContext<?>> currentEvaluator;
    private float currentSeekTime;
    private boolean currentDeprecatedMode;
    private final EulerNlerpScratch rotScratch = new EulerNlerpScratch();

    public AnimationProcessor(AnimatableEntity<TEntity> animatable) {
        this.animatable = animatable;
    }

    public void tickAnimation(AnimationEvent<AnimatableEntity<TEntity>> event, AnimationContext<?> context, boolean z, boolean z2) {
        tickAnimation(event, context, z, z2, false);
    }

    public void tickAnimation(AnimationEvent<AnimatableEntity<TEntity>> event, AnimationContext<?> context, boolean advanceControllers, boolean allowEffects, boolean resamplePose) {
        context.setStorage(this.animationStorage);
        context.setRandom(this.random);
        context.setAudioPlayerManager(this.audioPlayerManager);
        ExpressionEvaluator<AnimationContext<?>> evaluator = ExpressionEvaluator.evaluator(context);
        float seekTime = event.currentTick;
        if (seekTime - this.lastAudioTickTime >= 1200.0f) {
            this.audioPlayerManager.tick();
            this.lastAudioTickTime = seekTime;
        } else if (this.lastAudioTickTime > seekTime) {
            this.lastAudioTickTime = seekTime;
        }
        preProcess(evaluator);
        AnimationData manager = this.animatable.getAnimationData();
        this.currentEvaluator = evaluator;
        this.currentSeekTime = seekTime;
        try {
            for (IAnimationController controller : manager.getAnimationControllers()) {
                context.setAnimationControllerContext(null);
                context.setPlaybackFlags(null);
                if (this.needsInit) {
                    controller.init(this.bones, this.initExpressions);
                }
                if (advanceControllers) {
                    controller.process(event, evaluator, allowEffects);
                } else if (resamplePose && controller.supportsPoseResampling()) {
                    controller.samplePose(seekTime, evaluator);
                }
                this.currentDeprecatedMode = controller.isDeprecatedMode();
                controller.forEachTransform(this.transformConsumer);
            }
        } finally {
            this.currentEvaluator = null;
            event.setController(null);
            context.setIsClientSide(false);
            context.setAnimationControllerContext(null);
            context.setPlaybackFlags(null);
        }
        this.needsInit = false;
        // Compact once in animation order when many bones finish on the same frame.
        float resetSpeed = manager.getResetSpeed();
        int retained = 0;
        int count = modelRendererList.size();
        for (int index = 0; index < count; index++) {
            BoneTopLevelSnapshot topLevelSnapshot = modelRendererList.get(index);
            boolean runningAnimation = false;
            if (topLevelSnapshot.isCurrentlyRunningRotationAnimation) {
                runningAnimation = true;
                topLevelSnapshot.isCurrentlyRunningRotationAnimation = false;
                topLevelSnapshot.prevRotation = null;
            } else {
                float percentageReset = (seekTime - topLevelSnapshot.mostRecentResetRotationTick) / resetSpeed;
                if (percentageReset < 1.0f) {
                    if (topLevelSnapshot.prevRotation == null) {
                        topLevelSnapshot.prevRotation = new Vector3f(topLevelSnapshot.rotation);
                    }
                    runningAnimation = true;
                    MathUtil.nlerpEulerAngles(percentageReset, topLevelSnapshot.prevRotation, MathUtil.ZERO, topLevelSnapshot.bone.getInitialRotation(), topLevelSnapshot.rotation, this.rotScratch);
                } else {
                    topLevelSnapshot.rotation.set(MathUtil.ZERO);
                }
            }
            if (topLevelSnapshot.isCurrentlyRunningPositionAnimation) {
                runningAnimation = true;
                topLevelSnapshot.isCurrentlyRunningPositionAnimation = false;
                topLevelSnapshot.prevPosition = null;
            } else {
                float percentageReset = (seekTime - topLevelSnapshot.mostRecentResetPositionTick) / resetSpeed;
                if (percentageReset < 1.0f) {
                    if (topLevelSnapshot.prevPosition == null) {
                        topLevelSnapshot.prevPosition = new Vector3f(topLevelSnapshot.position);
                    }
                    runningAnimation = true;
                    MathUtil.lerpValues(percentageReset, topLevelSnapshot.prevPosition, MathUtil.ZERO, topLevelSnapshot.position);
                } else {
                    topLevelSnapshot.position.set(0.0f, 0.0f, 0.0f);
                }
            }
            if (topLevelSnapshot.isCurrentlyRunningScaleAnimation) {
                runningAnimation = true;
                topLevelSnapshot.isCurrentlyRunningScaleAnimation = false;
                topLevelSnapshot.prevScale = null;
            } else {
                float percentageReset = (seekTime - topLevelSnapshot.mostRecentResetScaleTick) / resetSpeed;
                if (percentageReset < 1.0f) {
                    if (topLevelSnapshot.prevScale == null) {
                        topLevelSnapshot.prevScale = new Vector3f(topLevelSnapshot.scale);
                    }
                    runningAnimation = true;
                    MathUtil.lerpValues(percentageReset, topLevelSnapshot.prevScale, MathUtil.ONE, topLevelSnapshot.scale);
                } else {
                    topLevelSnapshot.scale.set(1.0f, 1.0f, 1.0f);
                }
            }
            topLevelSnapshot.reset();
            if (runningAnimation) {
                if (retained != index) modelRendererList.set(retained, topLevelSnapshot);
                retained++;
            } else {
                topLevelSnapshot.isCurrentlyRunningAnimation = false;
            }
        }
        if (retained < count) modelRendererList.removeElements(retained, count);
        postProcess(evaluator);
    }

    private void applyTransform(BoneTransformProvider provider) {
        final BoneTopLevelSnapshot snapshot = provider.getBoneTarget();
        if (!snapshot.isCurrentlyRunningAnimation) {
            snapshot.isCurrentlyRunningAnimation = true;
            this.modelRendererList.add(snapshot);
        }
        final ExpressionEvaluator<AnimationContext<?>> evaluator = this.currentEvaluator;
        final float seekTime = this.currentSeekTime;

        TransitionVector3f rot = provider.getRotation(evaluator);
        if (rot != null) {
            Vector3f vector3f = snapshot.currentValue;
            if (!snapshot.isCurrentlyRunningRotationAnimation) {
                snapshot.isCurrentlyRunningRotationAnimation = true;
                snapshot.rotation.set(0.0f, 0.0f, 0.0f);
            }
            snapshot.mostRecentResetRotationTick = seekTime;
            if (this.currentDeprecatedMode) {
                vector3f.add(rot);
                snapshot.rotation.set(vector3f);
            } else {
                rot.applyRotationBlendTo(snapshot.rotation, snapshot.bone.getInitialRotation(), this.rotScratch);
                vector3f.set(snapshot.rotation);
            }
        }

        TransitionVector3f pos = provider.getPosition(evaluator);
        if (pos != null) {
            if (!snapshot.isCurrentlyRunningPositionAnimation) {
                snapshot.isCurrentlyRunningPositionAnimation = true;
                snapshot.position.set(0.0f, 0.0f, 0.0f);
            }
            snapshot.mostRecentResetPositionTick = seekTime;
            pos.applyLinearBlendTo(snapshot.position);
        }

        TransitionVector3f scale = provider.getScale(evaluator);
        if (scale != null) {
            if (!snapshot.isCurrentlyRunningScaleAnimation) {
                snapshot.isCurrentlyRunningScaleAnimation = true;
                snapshot.scale.set(1.0f, 1.0f, 1.0f);
            }
            snapshot.mostRecentResetScaleTick = seekTime;
            scale.applyLinearBlendTo(snapshot.scale);
        }
    }

    @Nullable
    public IBone getBone(int i) {
        return bones.bone(i);
    }

    public void reset() {
        this.bones = IndexedBoneSnapshots.EMPTY;
        this.modelRendererList.clear();
        this.animationStorage.initialize(null);
        this.initExpressions = Object2ReferenceMaps.emptyMap();
        this.pendingExpressions.clear();
        this.playerUpdate = null;
        this.directUpdate = null;
        this.audioPlayerManager.stopAll();
    }

    public void initBones(AnimatedGeoModel model, Object2ReferenceMap<String, List<IValue>> object2ReferenceMap) {
        reset();
        this.bones = IndexedBoneSnapshots.forModel(model);
        this.needsInit = true;
        this.initExpressions = object2ReferenceMap;
    }

    public void setRoamingProperties(@Nullable Struct struct) {
        if (struct != null) {
            this.animationStorage.setScoped(ROAMING_STRUCT_NAME, struct);
        }
    }

    public boolean isDisabled() {
        return this.bones.isEmpty();
    }

    public boolean supportsPoseResampling() {
        if (this.needsInit || this.playerUpdate != null || !this.pendingExpressions.isEmpty()) return false;
        for (IAnimationController controller : this.animatable.getAnimationData().getAnimationControllers()) {
            if (!controller.supportsPoseResampling()) return false;
        }
        return true;
    }

    /** Called on the animation thread immediately before evaluating this pose. */
    public void preparePlayerUpdate(IValue value) {
        if (playerUpdate == null || playerUpdate.IValue != value) {
            playerUpdate = new PendingExpression(value, true, true, null);
        }
        if (directUpdate == null && pendingExpressions.isEmpty()) {
            directUpdate = playerUpdate;
        } else {
            // The first pose and debugger watches can already have work queued ahead of player_update.
            pendingExpressions.add(playerUpdate);
        }
    }

    private void preProcess(ExpressionEvaluator<AnimationContext<?>> evaluator) {
        if (directUpdate != null) {
            PendingExpression update = directUpdate;
            directUpdate = null;
            postProcess(update, evaluator);
        }
        if (pendingExpressions.isEmpty()) return;
        Iterator<PendingExpression> it = this.pendingExpressions.iterator();
        while (it.hasNext()) {
            PendingExpression next = it.next();
            if (next.executeBeforeAnimation) {
                postProcess(next, evaluator);
                it.remove();
            }
        }
    }

    private void postProcess(ExpressionEvaluator<AnimationContext<?>> evaluator) {
        if (pendingExpressions.isEmpty()) return;
        Iterator<PendingExpression> it = this.pendingExpressions.iterator();
        while (it.hasNext()) {
            PendingExpression next = it.next();
            if (!next.executeBeforeAnimation) {
                postProcess(next, evaluator);
                it.remove();
            }
        }
    }

    private void postProcess(PendingExpression value, ExpressionEvaluator<AnimationContext<?>> evaluator) {
        String result;
        try {
            Object ret;
            try {
                evaluator.entity().setIsClientSide(value.isClientPlayer);
                ret = value.IValue.evalSafe(evaluator);
            } catch (Throwable th) {
                ret = result = "Error: " + th.getMessage();
                evaluator.entity().setIsClientSide(false);
            }
            if (value.callback == null) {
                evaluator.entity().setIsClientSide(false);
                return;
            }
            result = ret == null ? "null" : ret instanceof String ? "'" + ret + "'" : ret.toString();
            evaluator.entity().setIsClientSide(false);
            value.callback.accept(result);
        } catch (Throwable th2) {
            evaluator.entity().setIsClientSide(false);
            throw th2;
        }
    }

    public void execute(IValue value, boolean isClientPlayer, boolean executeBeforeAnimation, @Nullable Consumer<String> resultConsumer) {
        this.pendingExpressions.add(new PendingExpression(value, isClientPlayer, executeBeforeAnimation, resultConsumer));
    }

    public IForeignVariableStorage getPublicVariableStorage() {
        return this.animationStorage;
    }

    public void forEachPropertyName(Consumer<String> consumer) {
        this.animationStorage.forEachPropertyName(consumer);
    }

    private record PendingExpression(IValue IValue, boolean isClientPlayer, boolean executeBeforeAnimation, Consumer<String> callback) {
    }
}
