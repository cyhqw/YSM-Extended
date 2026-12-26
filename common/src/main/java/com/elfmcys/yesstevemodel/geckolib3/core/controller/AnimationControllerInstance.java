package com.elfmcys.yesstevemodel.geckolib3.core.controller;

import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.AnimationState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.InstructionKeyFrameExecutor;
import com.elfmcys.yesstevemodel.geckolib3.core.event.SoundKeyFrameExecutor;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.*;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.BoneKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.TransitionKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.BoneSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.BoneTopLevelSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.IndexedBoneSnapshots;
import com.elfmcys.yesstevemodel.geckolib3.core.util.MathUtil;
import com.elfmcys.yesstevemodel.geckolib3.core.util.EulerNlerpScratch;
import com.elfmcys.yesstevemodel.geckolib3.util.IInterpolable;
import com.elfmcys.yesstevemodel.geckolib3.util.InterpolationLookup;
import com.elfmcys.yesstevemodel.geckolib3.util.TicksInterpolator;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;

public class AnimationControllerInstance {
    private IndexedBoneSnapshots boneTargets = IndexedBoneSnapshots.EMPTY;
    private final Int2ReferenceOpenHashMap<BoneAnimationQueue> boneAnimationQueues;

    private final ReferenceArrayList<BoneAnimationQueue> activeBoneAnimationQueues;

    private final AnimationControllerContext context;

    /**
     * 实体对象
     */
    private final AnimatableEntity<?> animatable;

    private final boolean isScaleTransitionSpecial;

    private final float defaultTransitionTick = 3.0f;

    private AnimationState animationState;

    private float tickOffset;

    private IInterpolable transitionInterpolator;
    private boolean shortestRotation = true;
    private EulerNlerpScratch endingRotationScratch;

    private float savedEndingTick;

    private String lastRequestedAnimation;
    private ILoopType lastRequestedLoop;

    private Animation pendingAnimation;

    private Animation currentAnimation;

    private ILoopType currentAnimationLoop;

    private InstructionKeyFrameExecutor instructionExecutor;

    private SoundKeyFrameExecutor soundExecutor;

    private boolean isAnimationFinished;

    public AnimationControllerInstance(AnimatableEntity<?> animatable, float transitionLengthTicks) {
        this(animatable, transitionLengthTicks, false);
    }

    public AnimationControllerInstance(AnimatableEntity<?> animatable, float transitionLengthTicks, boolean isScaleTransitionSpecial) {
        this.boneAnimationQueues = new Int2ReferenceOpenHashMap<>();
        this.activeBoneAnimationQueues = new ReferenceArrayList<>();
        this.context = new AnimationControllerContext();
        this.animationState = AnimationState.IDLE;
        this.lastRequestedAnimation = null;
        this.pendingAnimation = null;
        this.isAnimationFinished = true;
        this.animatable = animatable;
        this.transitionInterpolator = new TicksInterpolator(transitionLengthTicks);
        this.isScaleTransitionSpecial = isScaleTransitionSpecial;
        this.tickOffset = 0.0f;
    }

    public void initBoneQueues(List<BoneTopLevelSnapshot> list) {
        fullReset();
        this.boneTargets = IndexedBoneSnapshots.of(list);
    }

    public void setAnimation(@Nullable String animationName) {
        setAnimation(animationName, null);
    }

    public void setAnimation(@Nullable String animationName, @Nullable ILoopType loopType) {
        if (animationName == null) {
            cancelAnimation();
            return;
        }
        if (animationName.equals(this.lastRequestedAnimation) && this.lastRequestedLoop == loopType) {
            return;
        }
        clearAnimation();
        this.lastRequestedAnimation = animationName;
        this.lastRequestedLoop = loopType;
        this.pendingAnimation = this.animatable.getAnimation(animationName);
        this.currentAnimationLoop = loopType != null || this.pendingAnimation == null ? loopType : this.pendingAnimation.loop;
    }

    public void process(float tick, ExpressionEvaluator<AnimationContext<?>> evaluator, boolean z) {
        evaluator.entity().setAnimationControllerContext(this.context);
        float adjustedTick = adjustTick(tick);
        if (this.animationState == AnimationState.ENDING_TRANSITION && adjustedTick >= defaultTransitionTick) {
            clearAnimation();
        }
        if (this.animationState == AnimationState.IDLE) {
            this.context.executeRenderLayers(evaluator);
            if (!applyPendingAnimation()) {
                return;
            }
            this.tickOffset = tick;
            adjustedTick = 0.0f;
            if (this.transitionInterpolator.getProgress() > 0.0f) {
                this.animationState = AnimationState.BEGINNING_TRANSITION;
            } else {
                this.animationState = AnimationState.RUNNING;
            }
        }
        if (this.animationState == AnimationState.BEGINNING_TRANSITION) {
            if (adjustedTick < this.transitionInterpolator.getProgress()) {
                this.context.setAnimTime(0.0f);
                processBeginningTransition(evaluator, adjustedTick);
                return;
            } else {
                adjustedTick -= this.transitionInterpolator.getProgress();
                this.tickOffset = tick - adjustedTick;
                this.animationState = AnimationState.RUNNING;
            }
        }
        if (this.animationState == AnimationState.RUNNING && this.currentAnimationLoop == ILoopType.EDefaultLoopTypes.PLAY_ONCE
                && adjustedTick > 0.0f && adjustedTick >= this.currentAnimation.animationLength) {
            executeRemainingEvents(evaluator, z);
            startEndingTransition(tick, evaluator, true);
            this.context.executeRenderLayers(evaluator);
            adjustedTick = 0.0f;
        }
        if (this.animationState == AnimationState.RUNNING) {
            if (adjustedTick > this.currentAnimation.animationLength) {
                this.isAnimationFinished = true;
                if (this.currentAnimationLoop == ILoopType.EDefaultLoopTypes.LOOP) {
                    this.context.executeRenderLayers(evaluator);
                    if (this.currentAnimation.animationLength > 0.0f) {
                        adjustedTick %= this.currentAnimation.animationLength;
                    } else {
                        adjustedTick = 0.0f;
                    }
                    executeRemainingEvents(evaluator, z);
                    this.tickOffset = tick - adjustedTick;
                } else if (this.currentAnimationLoop == ILoopType.EDefaultLoopTypes.HOLD_ON_LAST_FRAME) {
                    adjustedTick = this.currentAnimation.animationLength;
                }
            }
            this.context.setAnimTime(adjustedTick / 20.0f);
            executeTimelineEvents(evaluator, adjustedTick, z);
            processRunningAnimation(evaluator, adjustedTick);
            return;
        }
        if (this.animationState == AnimationState.ENDING_TRANSITION) {
            if (adjustedTick > defaultTransitionTick) {
                adjustedTick = defaultTransitionTick;
            }
            this.context.setAnimTime(this.savedEndingTick / 20.0f);
            processEndingTransition(evaluator, adjustedTick);
        }
    }

    public AnimationControllerContext getContext() {
        return this.context;
    }

    /**
     * Samples an already selected numeric animation. State changes, looping events,
     * predicates and sounds still belong exclusively to process().
     */
    public void samplePose(float tick, ExpressionEvaluator<AnimationContext<?>> evaluator) {
        if (this.currentAnimation == null || this.animationState == AnimationState.IDLE) return;
        evaluator.entity().setAnimationControllerContext(this.context);
        float adjustedTick = adjustTick(tick);
        if (this.animationState == AnimationState.BEGINNING_TRANSITION) {
            float duration = this.transitionInterpolator.getProgress();
            if (adjustedTick < duration) {
                this.context.setAnimTime(0.0f);
                processBeginningTransition(evaluator, adjustedTick);
                return;
            }
            adjustedTick -= duration;
        }
        if (this.animationState != AnimationState.ENDING_TRANSITION) {
            float length = this.currentAnimation.animationLength;
            if (adjustedTick > length) {
                adjustedTick = this.currentAnimationLoop == ILoopType.EDefaultLoopTypes.LOOP && length > 0.0f
                        ? adjustedTick % length : length;
            }
            this.context.setAnimTime(adjustedTick / 20.0f);
            processRunningAnimation(evaluator, adjustedTick);
        } else if (this.animationState == AnimationState.ENDING_TRANSITION) {
            this.context.setAnimTime(this.savedEndingTick / 20.0f);
            processEndingTransition(evaluator, Math.min(adjustedTick, defaultTransitionTick));
        }
    }

    private void executeRemainingEvents(ExpressionEvaluator<AnimationContext<?>> animationTick, boolean z) {
        this.context.setAnimTime(this.currentAnimation.animationLength / 20.0f);
        if (this.instructionExecutor != null) {
            this.instructionExecutor.executeRemaining(animationTick, z);
            this.instructionExecutor.reset();
        }
        if (this.soundExecutor != null) {
            this.soundExecutor.reset();
        } else {
            this.context.stopSounds();
        }
    }

    public void executeRenderLayers(ExpressionEvaluator<AnimationContext<?>> evaluator) {
        evaluator.entity().setAnimationControllerContext(this.context);
        this.context.executeRenderLayers(evaluator);
        evaluator.entity().setAnimationControllerContext(null);
    }

    private void executeTimelineEvents(ExpressionEvaluator<AnimationContext<?>> evaluator, float currentTick, boolean isActive) {
        if (this.soundExecutor != null) {
            this.soundExecutor.playSound(this.animatable, currentTick, isActive);
        }
        if (this.instructionExecutor != null) {
            this.instructionExecutor.executeTo(evaluator, currentTick, isActive);
        }
    }

    private void startEndingTransition(float tick, ExpressionEvaluator<AnimationContext<?>> evaluator, boolean atEnd) {
        if (this.animationState == AnimationState.RUNNING || this.animationState == AnimationState.BEGINNING_TRANSITION) {
            evaluator.entity().setAnimationControllerContext(this.context);
            float adjustedTick = adjustTick(tick);
            float sampleTick = Math.min(adjustedTick, this.currentAnimation.animationLength);
            for (BoneAnimationQueue animationQueue : this.activeBoneAnimationQueues) {
                animationQueue.rotationOutput = sampleTimeline(animationQueue.rotationTimeline, atEnd ? null : animationQueue.rotationQueue, sampleTick, evaluator, animationQueue.topLevelSnapshot.bone.getInitialRotation());
                animationQueue.positionOutput = sampleTimeline(animationQueue.positionTimeline, atEnd ? null : animationQueue.positionQueue, sampleTick, evaluator, null);
                animationQueue.scaleOutput = sampleTimeline(animationQueue.scaleTimeline, atEnd ? null : animationQueue.scaleQueue, sampleTick, evaluator, null);
            }
            this.tickOffset = tick;
            if (this.animationState == AnimationState.RUNNING) {
                if (adjustedTick > this.currentAnimation.animationLength) {
                    adjustedTick = this.currentAnimation.animationLength;
                }
                this.savedEndingTick = adjustedTick;
            } else {
                this.savedEndingTick = 0.0f;
            }
            this.isAnimationFinished = true;
            this.animationState = AnimationState.ENDING_TRANSITION;
        }
    }

    @Nullable
    private Vector3f sampleTimeline(@Nullable InterpolationLookup<BoneKeyFrame> timeline, @Nullable AnimationPoint point, float tick, ExpressionEvaluator<AnimationContext<?>> evaluator, @Nullable Vector3f initialRotation) {
        if (point instanceof TransitionPoint transition) {
            if (initialRotation == null || !transition.shortestRotation) return new Vector3f(transition.getLerpPoint(evaluator));
            if (this.endingRotationScratch == null) this.endingRotationScratch = new EulerNlerpScratch();
            Vector3f result = new Vector3f();
            MathUtil.nlerpEulerAngles(transition.getLerpFactor(), transition.getOffsetPoint(), transition.evaluateRaw(evaluator), initialRotation, result, this.endingRotationScratch);
            return result;
        }
        if (point != null && point.cachedValue != null) {
            return new Vector3f(point.cachedValue);
        }
        if (timeline == null) {
            return null;
        }
        BoneKeyFrame frame = timeline.getAtTime(tick);
        if (frame == null) {
            return null;
        }
        float frameTick = tick - frame.getStartTick();
        float frameLength = frame.getEndTick() - frame.getStartTick();
        return frame.evaluate(evaluator, frameLength <= 0.0f ? 1.0f : Math.min(frameTick / frameLength, 1.0f), new Vector3f());
    }

    private void processBeginningTransition(ExpressionEvaluator<AnimationContext<?>> evaluator, float tick) {
        TransitionPoint transitionPoint;
        float blendWeight = this.currentAnimation.blendWeight != null ? this.currentAnimation.blendWeight.evalAsFloat(evaluator) : 1.0f;
        float lerpFactor = this.transitionInterpolator.interpolate(tick);
        for (BoneAnimationQueue boneAnimationQueue : this.activeBoneAnimationQueues) {
            boneAnimationQueue.setBlendWeight(blendWeight);
            BoneSnapshot boneSnapshot = boneAnimationQueue.snapshot();
            if (boneAnimationQueue.rotationTimeline != null) {
                boneAnimationQueue.rotationQueue = getTransitionPointAtTick(boneAnimationQueue.rotationTimeline, tick, lerpFactor, boneSnapshot.rotation, boneAnimationQueue.rotationQueue);
            }
            if (boneAnimationQueue.positionTimeline != null) {
                boneAnimationQueue.positionQueue = getTransitionPointAtTick(boneAnimationQueue.positionTimeline, tick, lerpFactor, boneSnapshot.position, boneAnimationQueue.positionQueue);
            }
            if (boneAnimationQueue.scaleTimeline != null) {
                if (this.isScaleTransitionSpecial) {
                    transitionPoint = getTransitionPointAtTick(boneAnimationQueue.scaleTimeline, this.transitionInterpolator.getProgress(), 1.0f, boneSnapshot.scale, boneAnimationQueue.scaleQueue);
                } else {
                    transitionPoint = getTransitionPointAtTick(boneAnimationQueue.scaleTimeline, tick, lerpFactor, boneSnapshot.scale, boneAnimationQueue.scaleQueue);
                }
                boneAnimationQueue.scaleQueue = transitionPoint;
            }
        }
    }

    private void processRunningAnimation(ExpressionEvaluator<AnimationContext<?>> evaluator, float tick) {
        float blendWeight = this.currentAnimation.blendWeight != null ? this.currentAnimation.blendWeight.evalAsFloat(evaluator) : 1.0f;
        for (BoneAnimationQueue boneAnimationQueue : this.activeBoneAnimationQueues) {
            boneAnimationQueue.setBlendWeight(blendWeight);
            if (boneAnimationQueue.rotationTimeline != null) {
                BoneKeyFrame frame = boneAnimationQueue.rotationTimeline.getAtTime(tick);
                boneAnimationQueue.rotationQueue = boneAnimationQueue.updateRotationPoint(tick - frame.getStartTick(), frame, this.context);
            }
            if (boneAnimationQueue.positionTimeline != null) {
                BoneKeyFrame frame = boneAnimationQueue.positionTimeline.getAtTime(tick);
                boneAnimationQueue.positionQueue = boneAnimationQueue.updatePositionPoint(tick - frame.getStartTick(), frame, this.context);
            }
            if (boneAnimationQueue.scaleTimeline != null) {
                BoneKeyFrame frame = boneAnimationQueue.scaleTimeline.getAtTime(tick);
                boneAnimationQueue.scaleQueue = boneAnimationQueue.updateScalePoint(tick - frame.getStartTick(), frame, this.context);
            }
        }
    }

    private void processEndingTransition(ExpressionEvaluator<AnimationContext<?>> evaluator, float f) {
        float fMo1906xaffeef43 = this.currentAnimation.blendWeight != null ? this.currentAnimation.blendWeight.evalAsFloat(evaluator) : 1.0f;
        for (BoneAnimationQueue boneAnimationQueue : this.activeBoneAnimationQueues) {
            boneAnimationQueue.setBlendWeight(fMo1906xaffeef43);
            if (boneAnimationQueue.rotationOutput != null) {
                boneAnimationQueue.rotationQueue = getConstantPointAtTick(f, boneAnimationQueue.rotationOutput, boneAnimationQueue.overrideMode, boneAnimationQueue.rotationQueue);
            }
            if (boneAnimationQueue.positionOutput != null) {
                boneAnimationQueue.positionQueue = getConstantPointAtTick(f, boneAnimationQueue.positionOutput, boneAnimationQueue.overrideMode, boneAnimationQueue.positionQueue);
            }
            if (boneAnimationQueue.scaleOutput != null) {
                boneAnimationQueue.scaleQueue = getConstantPointAtTick(f, boneAnimationQueue.scaleOutput, boneAnimationQueue.overrideMode, boneAnimationQueue.scaleQueue);
            }
        }
    }

    public void resetAllQueues() {
        if (this.animationState != AnimationState.IDLE) {
            for (BoneAnimationQueue activeBoneAnimationQueue : this.activeBoneAnimationQueues) {
                activeBoneAnimationQueue.resetQueues();
            }
        }
    }

    /**
     * 当前关键帧播放进度
     **/
    /**
     * 返过渡进度
     **/
    private TransitionPoint getTransitionPointAtTick(InterpolationLookup<BoneKeyFrame> frames, float tick, float lerpFactor, Vector3f offsetPoint, AnimationPoint previous) {
        if (previous instanceof TransitionPoint point && point.shortestRotation == this.shortestRotation) {
            point.advance(tick, this.transitionInterpolator.getProgress(), lerpFactor);
            return point;
        }
        return new TransitionPoint(tick, lerpFactor, this.transitionInterpolator.getProgress(), offsetPoint, (TransitionKeyFrame) frames.getFirst(), this.context, this.shortestRotation);
    }

    /**
     * 静态动画点
     */
    private ConstantPoint getConstantPointAtTick(float tick, Vector3f offsetPoint, boolean isInstant, AnimationPoint previous) {
        if (previous instanceof ConstantPoint point && point.value == offsetPoint) {
            point.currentTick = tick;
            return point;
        }
        return new ConstantPoint(tick, isInstant ? 0.0f : defaultTransitionTick, offsetPoint, this.context);
    }

    private boolean applyPendingAnimation() {
        if (this.pendingAnimation == null) {
            return false;
        }
        this.currentAnimation = this.pendingAnimation;
        this.pendingAnimation = null;
        this.isAnimationFinished = false;
        for (BoneAnimation animation : this.animatable.getAnimationBones(this.currentAnimation)) {
            BoneAnimationQueue queue = this.boneAnimationQueues.get(animation.boneId);
            if (queue == null) {
                BoneTopLevelSnapshot target = this.boneTargets.byId(animation.boneId);
                if (target == null) continue;
                queue = new BoneAnimationQueue(target);
                this.boneAnimationQueues.put(animation.boneId, queue);
            }
            queue.applyAnimation(animation, !animation.scaleKeyFrames.isEmpty());
            this.activeBoneAnimationQueues.add(queue);
        }
        this.instructionExecutor = this.currentAnimation.customInstructionKeyframes.isEmpty() ? null : new InstructionKeyFrameExecutor(this.currentAnimation.customInstructionKeyframes);
        this.soundExecutor = this.currentAnimation.soundKeyFrames.isEmpty() ? null : new SoundKeyFrameExecutor(this.currentAnimation.soundKeyFrames, this.context.getAudioPlayerManager());
        return true;
    }

    private void clearAnimation() {
        if (this.animationState != AnimationState.IDLE) {
            this.animationState = AnimationState.IDLE;
            this.context.stopSounds();
            this.soundExecutor = null;
            this.instructionExecutor = null;
            for (BoneAnimationQueue activeBoneAnimationQueue : this.activeBoneAnimationQueues) {
                activeBoneAnimationQueue.clear();
            }
            this.activeBoneAnimationQueues.clear();
            this.currentAnimation = null;
            this.isAnimationFinished = true;
        }
    }

    public Animation getCurrentAnimation() {
        return this.currentAnimation;
    }

    public AnimationState getAnimationState() {
        return this.animationState;
    }

    public ReferenceArrayList<BoneAnimationQueue> getActiveBoneAnimationQueues() {
        return this.activeBoneAnimationQueues;
    }

    public boolean isAnimationFinished() {
        return this.isAnimationFinished;
    }

    public void setTransitionInterpolator(IInterpolable interpolable) {
        setTransitionInterpolator(interpolable, true);
    }

    void setTransitionInterpolator(IInterpolable interpolable, boolean shortestRotation) {
        this.transitionInterpolator = interpolable;
        this.shortestRotation = shortestRotation;
    }

    public float getInterpolated() {
        return this.transitionInterpolator.getProgress() / 20.0f;
    }

    void setLinearTransitionSeconds(float seconds) {
        if (Float.isFinite(seconds) && seconds >= 0.0f && (!(this.transitionInterpolator instanceof TicksInterpolator)
                || this.transitionInterpolator.getProgress() != seconds * 20.0f)) {
            this.transitionInterpolator = new TicksInterpolator(seconds);
        }
    }

    public float adjustTick(float tick) {
        return Math.max(tick - this.tickOffset, 0.0f);
    }

    public void stopSound() {
        this.context.stopSounds();
    }

    public void cancelAnimation() {
        this.lastRequestedAnimation = null;
        this.lastRequestedLoop = null;
        this.currentAnimationLoop = null;
        this.pendingAnimation = null;
        clearAnimation();
    }

    public void fullReset() {
        cancelAnimation();
        this.boneAnimationQueues.clear();
        this.boneTargets = IndexedBoneSnapshots.EMPTY;
        this.context.reset();
    }

    public void resetRequestedAnimation() {
        this.lastRequestedAnimation = null;
    }

    public void beginEndingTransition(float tick, ExpressionEvaluator<AnimationContext<?>> evaluator) {
        startEndingTransition(tick, evaluator, false);
    }
}
