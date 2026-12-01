package com.elfmcys.yesstevemodel.geckolib3.core.controller;

import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.TransitionPoint;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationState;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.audio.PlaybackFlags;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.AnimationPoint;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimationQueue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.BoneTopLevelSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.IndexedBoneSnapshots;
import com.elfmcys.yesstevemodel.geckolib3.core.util.EulerNlerpScratch;
import com.elfmcys.yesstevemodel.geckolib3.core.util.MathUtil;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.ConstantPoint;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.util.TransitionVector3f;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntReferenceImmutablePair;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;
import java.util.function.Consumer;

public class AnimationControllerRuntime<T extends AnimatableEntity<?>> implements IAnimationController<T> {

    private static final int MAX_DEPTH = 5;

    private final T animatable;

    private final String name;

    private final float transitionLengthTicks;

    private IndexedBoneSnapshots boneTargets = IndexedBoneSnapshots.EMPTY;

    @Nullable
    private AnimationController animationEntries;

    @Nullable
    private AnimationState currentEntry;

    @Nullable
    private String displayName;

    @Nullable
    private AnimationControllerRuntime<T> childController;

    private final ReferenceArrayList<AnimationSlot> animationSlots = new ReferenceArrayList<>(8);

    private int activeSlotCount = 0;

    private final Int2ReferenceOpenHashMap<BoneBlendState> boneTransformMap = new Int2ReferenceOpenHashMap<>(64);

    private final ReferenceArrayList<BoneBlendState> activeBoneTransforms = new ReferenceArrayList<>(16);

    private boolean needsRebuild = false;

    private final IntOpenHashSet visitedEntries = new IntOpenHashSet(4);

    @Nullable
    private String parentName = null;

    private int depth = 1;

    private final PlaybackFlags playbackFlags = new PlaybackFlags(true);

    public AnimationControllerRuntime(T animatable, String name, float transitionLengthTicks) {
        this.animatable = animatable;
        this.name = name;
        this.transitionLengthTicks = transitionLengthTicks;
    }

    @Override
    public void process(AnimationEvent<T> event, ExpressionEvaluator<AnimationContext<?>> evaluator, boolean allowEffects) {
        if (this.animationEntries == null) {
            return;
        }
        evaluator.entity().setAnimationControllerContext(null);
        evaluator.entity().setPlaybackFlags(this.playbackFlags);
        float currentTick = event.currentTick;
        this.visitedEntries.clear();
        boolean transitioned = false;
        while (evaluateTransitions(evaluator, allowEffects)) {
            transitioned = true;
            if (this.activeSlotCount != 0) {
                break;
            }
        }
        if (this.currentEntry != null && this.currentEntry.getSubName() != null && this.depth != MAX_DEPTH) {
            if (transitioned) {
                String subControllerName = this.depth > 1 ? this.parentName + "." + this.currentEntry.getSubName() : this.currentEntry.getSubName();
                AnimationController childController = this.animatable.getAnimationEntries(this.name + "." + subControllerName);
                if (childController != null) {
                    if (this.childController == null) {
                        this.childController = new AnimationControllerRuntime<>(this.animatable, this.name, this.transitionLengthTicks);
                        this.childController.initWithBones(this.boneTargets, childController);
                    } else {
                        this.childController.updateAnimationEntries(childController);
                    }
                    this.childController.setParentInfo(subControllerName, this.depth + 1);
                } else {
                    if (this.childController != null) {
                        this.childController.reset();
                        this.childController = null;
                    }
                    setFinishedFlags(true, true);
                }
            }
            if (this.childController != null) {
                this.childController.process(event, evaluator, allowEffects);
            }
            return;
        }
        for (int slotIndex = 0; slotIndex < this.activeSlotCount; slotIndex++) {
            AnimationSlot slot = this.animationSlots.get(slotIndex);
            evaluator.entity().setAnimationControllerContext(null);
            slot.getCondition().evaluate(evaluator);
            slot.getResampler().process(currentTick, evaluator, allowEffects && slot.getCondition().isActive());
        }
        if (this.needsRebuild) {
            for (int i2 = 0; i2 < this.activeSlotCount; i2++) {
                AnimationSlot slot2 = this.animationSlots.get(i2);
                for (BoneAnimationQueue boneQueue : slot2.animationControllerInstance.getActiveBoneAnimationQueues()) {
                    BoneBlendState blendState = this.boneTransformMap.get(boneQueue.topLevelSnapshot.boneId);
                    if (blendState == null) {
                        blendState = new BoneBlendState(boneQueue.topLevelSnapshot);
                        this.boneTransformMap.put(boneQueue.topLevelSnapshot.boneId, blendState);
                    }
                    if (!blendState.checkMarked()) {
                        blendState.mark();
                        this.activeBoneTransforms.add(blendState);
                    }
                    blendState.addBlendSource(slot2.condition, boneQueue);
                }
            }
            this.needsRebuild = false;
        }
    }

    @Override
    public String getName() {
        return this.name;
    }

    @Override
    public String getCurrentAnimation() {
        if (this.currentEntry != null) {
            if (this.currentEntry.getSubName() != null && this.childController != null) {
                return this.childController.getCurrentAnimation();
            }
            return this.displayName;
        }
        return "(null)";
    }

    private void updateDisplayName(String stateName) {
        if (this.depth > 1) {
            this.displayName = String.format("[%s] %s", this.parentName, stateName);
        } else {
            this.displayName = stateName;
        }
    }

    @Nullable
    public AnimationState getCurrentEntry() {
        return this.currentEntry;
    }

    public boolean isBuiltinAnimation() {
        return getBuiltinEntry() != null;
    }

    @Nullable
    AnimationState getBuiltinEntry() {
        if (this.currentEntry == null) return null;
        if (this.currentEntry.isBuiltinEntry()) return this.currentEntry;
        return this.currentEntry.getSubName() != null && this.childController != null ? this.childController.getBuiltinEntry() : null;
    }

    @Override
    public void init(List<BoneTopLevelSnapshot> list, Object2ReferenceMap<String, List<IValue>> object2ReferenceMap) {
        AnimationController childController = this.animatable.getAnimationEntries(this.name);
        if (childController != null) {
            initWithBones(list, childController);
        } else {
            reset();
        }
    }

    public void initWithBones(List<BoneTopLevelSnapshot> list, @NotNull AnimationController controller) {
        reset();
        this.animationEntries = controller;
        this.boneTargets = IndexedBoneSnapshots.of(list);
    }

    private void updateAnimationEntries(AnimationController controller) {
        this.animationEntries = controller;
    }

    private void setParentInfo(String parentName, int depth) {
        this.parentName = parentName;
        this.depth = depth;
    }

    private boolean evaluateTransitions(ExpressionEvaluator<AnimationContext<?>> evaluator, boolean allowEffects) {
        if (this.currentEntry == null) {
            AnimationState nextState = this.animationEntries.getStates().get(this.animationEntries.getStateId());
            if (nextState == null) {
                return false;
            }
            this.visitedEntries.add(nextState.getHashId());
            updateDisplayName(nextState.getName());
            transitionToEntry(nextState, evaluator, allowEffects);
            return true;
        }
        refreshFinishedFlags();
        for (IntReferenceImmutablePair<IValue> transition : this.currentEntry.getTransitions()) {
            if (transition.right().evalAsBoolean(evaluator)) {
                AnimationState nextState2 = this.animationEntries.getStates().get(transition.leftInt());
                if (nextState2 == null) continue;
                if (!this.visitedEntries.add(nextState2.getHashId())) {
                    return false;
                }
                updateDisplayName(nextState2.getName());
                transitionToEntry(nextState2, evaluator, allowEffects);
                return true;
            }
        }
        return false;
    }

    private void refreshFinishedFlags() {
        if (this.currentEntry != null && this.currentEntry.isBuiltinEntry()) return;
        if (this.currentEntry != null && this.currentEntry.getSubName() != null && this.depth < MAX_DEPTH) {
            if (this.childController != null && this.childController.currentEntry != null) {
                this.childController.refreshFinishedFlags();
                setFinishedFlags(this.childController.playbackFlags.isStopped(), this.childController.playbackFlags.isPaused());
            }
            return;
        }
        boolean anyActive = false;
        boolean anyFinished = false;
        boolean allFinished = true;
        for (int index = 0; index < this.activeSlotCount; index++) {
            AnimationSlot slot = this.animationSlots.get(index);
            if (!slot.condition.isActive()) continue;
            anyActive = true;
            boolean finished = slot.animationControllerInstance.isAnimationFinished();
            anyFinished |= finished;
            allFinished &= finished;
            if (anyFinished && !allFinished) break;
        }
        setFinishedFlags(!anyActive || anyFinished, allFinished);
    }

    void setBuiltinFinished(boolean finished) {
        setFinishedFlags(finished, finished);
        if (this.currentEntry != null && this.currentEntry.getSubName() != null && this.childController != null) {
            this.childController.setBuiltinFinished(finished);
        }
    }

    private void setFinishedFlags(boolean any, boolean all) {
        this.playbackFlags.setStopped(any);
        this.playbackFlags.setPaused(all);
    }

    private void transitionToEntry(@Nullable AnimationState nextState, ExpressionEvaluator<AnimationContext<?>> evaluator, boolean allowEffects) {
        if (nextState == null && this.currentEntry == null) {
            return;
        }
        this.playbackFlags.stopSounds();
        if (this.currentEntry != null && this.currentEntry.getSubName() != null && this.childController != null) {
            this.childController.transitionToEntry(null, evaluator, allowEffects);
        }
        evaluator.entity().setPlaybackFlags(this.playbackFlags);
        evaluator.entity().setAnimationControllerContext(null);
        evaluator.entity().setIsClientSide(allowEffects);
        if (this.currentEntry != null) {
            for (IValue value : this.currentEntry.getPostExpressions()) {
                value.evalSafe(evaluator);
            }
        }
        if (nextState != null) {
            for (IValue value : nextState.getPreExpressions()) {
                value.evalSafe(evaluator);
            }
            for (String str : nextState.getSoundEffects()) {
                if (allowEffects && StringUtils.isNotBlank(str)) {
                    this.playbackFlags.getAudioPlayerManager().playSound(evaluator.entity().geoInstance(), 0, str, false, null);
                }
            }
        }
        evaluator.entity().setIsClientSide(false);
        this.currentEntry = nextState;
        if (nextState != null && (nextState.isBuiltinEntry() || nextState.getSubName() != null)) {
            setFinishedFlags(false, false);
        }
        for (BoneBlendState activeBoneTransform : this.activeBoneTransforms) {
            activeBoneTransform.resetAndClear();
        }
        this.activeBoneTransforms.clear();
        this.needsRebuild = true;
        int size = (nextState == null || nextState.isBuiltinEntry() || nextState.getSubName() != null) ? 0 : nextState.getAnimations().size();
        for (int size2 = this.animationSlots.size(); size2 < size; size2++) {
            AnimationSlot slot = new AnimationSlot(this.animatable, this.transitionLengthTicks);
            slot.getResampler().initBoneQueues(this.boneTargets);
            this.animationSlots.add(slot);
        }
        for (int i = size; i < this.activeSlotCount; i++) {
            AnimationControllerInstance animInstance = this.animationSlots.get(i).animationControllerInstance;
            animInstance.executeRenderLayers(evaluator);
            animInstance.cancelAnimation();
        }
        this.activeSlotCount = size;
        for (int i = 0; i < size; i++) {
            AnimationSlot slot = this.animationSlots.get(i);
            Pair<String, IValue> pair = nextState.getAnimations().get(i);
            slot.getCondition().setExpression(pair.getRight());
            slot.getResampler().executeRenderLayers(evaluator);
            slot.getResampler().setTransitionInterpolator(nextState.getBlendTransition().asInterpolator(), nextState.isBlendViaShortestPath());
            slot.getResampler().resetRequestedAnimation();
            slot.getResampler().setAnimation(pair.getLeft());
        }
    }

    @Override
    public void forEachTransform(Consumer<BoneTransformProvider> consumer) {
        if (this.currentEntry != null) {
            if (this.currentEntry.getSubName() != null && this.childController != null) {
                this.childController.forEachTransform(consumer);
                return;
            }
            final ReferenceArrayList<BoneBlendState> list = this.activeBoneTransforms;
            final int size = list.size();
            for (int i = 0; i < size; i++) {
                BoneBlendState blendState = list.get(i);
                if (blendState.hasActiveSources()) {
                    consumer.accept(blendState);
                }
            }
        }
    }

    @Override
    public void reset() {
        this.boneTargets = IndexedBoneSnapshots.EMPTY;
        this.animationEntries = null;
        this.currentEntry = null;
        this.activeSlotCount = 0;
        this.activeBoneTransforms.clear();
        this.boneTransformMap.clear();
        if (this.childController != null) {
            this.childController.reset();
            this.childController = null;
        }
        for (AnimationSlot animationSlot : this.animationSlots) {
            animationSlot.animationControllerInstance.fullReset();
        }
        this.animationSlots.clear();
        this.playbackFlags.stopSounds();
        this.playbackFlags.setStopped(false);
        this.playbackFlags.setPaused(false);
    }

    private static class AnimationSlot {

        private final AnimationControllerInstance animationControllerInstance;

        private final ConditionalEvaluator condition = new ConditionalEvaluator();

        private AnimationSlot(AnimatableEntity<?> entity, float f) {
            this.animationControllerInstance = new AnimationControllerInstance(entity, f);
        }

        public ConditionalEvaluator getCondition() {
            return this.condition;
        }

        public AnimationControllerInstance getResampler() {
            return this.animationControllerInstance;
        }

    }

    private static class ConditionalEvaluator {

        @Nullable
        private IValue expression;

        private float weight = 1.0f;

        public void setExpression(@Nullable IValue value) {
            this.expression = value;
            this.weight = value == null ? 1.0f : 0.0f;
        }

        public void evaluate(ExpressionEvaluator<?> evaluator) {
            if (this.expression != null) {
                float value = this.expression.evalAsFloat(evaluator);
                this.weight = Float.isFinite(value) ? Math.clamp(value, 0.0f, 1.0f) : 0.0f;
            }
        }

        public boolean isActive() {
            return this.weight > 0.0f;
        }
    }

    private static class BoneBlendState implements BoneTransformProvider {

        private final BoneTopLevelSnapshot boneTarget;

        private final ReferenceArrayList<it.unimi.dsi.fastutil.Pair<ConditionalEvaluator, BoneAnimationQueue>> blendSources = new ReferenceArrayList<>(4);

        private boolean isMarked;

        // 复用这几个向量以避免每帧给每根骨头新建 3 个 TransitionVector3f
        // gc 在天上失望的看着你。。。
        private final TransitionVector3f rotationOut = new TransitionVector3f();
        private final TransitionVector3f positionOut = new TransitionVector3f();
        private final TransitionVector3f scaleOut = new TransitionVector3f(1.0f, 1.0f, 1.0f);
        private final Vector3f scaleLerpTmp = new Vector3f();
        private final EulerNlerpScratch rotScratch = new EulerNlerpScratch();

        public BoneBlendState(BoneTopLevelSnapshot snapshot) {
            this.boneTarget = snapshot;
        }

        public int getBoneId() {
            return this.boneTarget.boneId;
        }

        public void addBlendSource(ConditionalEvaluator evaluator, BoneAnimationQueue queue) {
            this.blendSources.add(it.unimi.dsi.fastutil.Pair.of(evaluator, queue));
        }

        public boolean hasActiveSources() {
            final int size = this.blendSources.size();
            for (int i = 0; i < size; i++) {
                var source = this.blendSources.get(i);
                if (source.left().isActive() && source.right().isActive()) {
                    return true;
                }
            }
            return false;
        }

        public boolean checkMarked() {
            return this.isMarked;
        }

        public void mark() {
            this.isMarked = true;
        }

        public void resetAndClear() {
            this.isMarked = false;
            this.blendSources.clear();
        }

        @Override
        public BoneTopLevelSnapshot getBoneTarget() {
            return this.boneTarget;
        }

        @Override
        public TransitionVector3f getRotation(ExpressionEvaluator<AnimationContext<?>> evaluator) {
            return blend(Channel.ROTATION, this.rotationOut, evaluator);
        }

        @Override
        public TransitionVector3f getPosition(ExpressionEvaluator<AnimationContext<?>> evaluator) {
            return blend(Channel.POSITION, this.positionOut, evaluator);
        }

        @Override
        public TransitionVector3f getScale(ExpressionEvaluator<AnimationContext<?>> evaluator) {
            return blend(Channel.SCALE, this.scaleOut, evaluator);
        }

        private enum Channel { ROTATION, POSITION, SCALE }

        private AnimationPoint activePoint(Channel channel, int index) {
            var source = this.blendSources.get(index);
            BoneAnimationQueue queue = source.right();
            if (!source.left().isActive() || !queue.isActive()) return null;
            return switch (channel) {
                case ROTATION -> queue.rotationQueue;
                case POSITION -> queue.positionQueue;
                case SCALE -> queue.scaleQueue;
            };
        }

        private TransitionVector3f blend(Channel channel, TransitionVector3f result, ExpressionEvaluator<AnimationContext<?>> evaluator) {
            int size = this.blendSources.size();
            int first = 0;
            AnimationPoint point = null;
            while (first < size && (point = activePoint(channel, first)) == null) first++;
            if (point == null) return null;

            TransitionPoint entry = point instanceof TransitionPoint transition ? transition : null;
            float release = point instanceof ConstantPoint ? point.getPercentCompleted() : 0.0f;
            for (int index = first + 1; index < size && (entry != null || release > 0.0f); index++) {
                AnimationPoint other = activePoint(channel, index);
                if (other == null) continue;
                if (!(other instanceof TransitionPoint transition) || entry == null || transition.getLerpFactor() != entry.getLerpFactor()) entry = null;
                release = other instanceof ConstantPoint ? Math.min(release, other.getPercentCompleted()) : 0.0f;
            }
            result.set(channel == Channel.SCALE ? 1.0f : 0.0f);
            result.percentCompleted = release;
            if (release >= 1.0f) return result;
            if (entry != null && Math.abs(entry.getLerpFactor()) < 1.0E-5f) {
                result.set(entry.getOffsetPoint());
                return result;
            }
            for (int index = first; index < size; index++) {
                if (index != first) point = activePoint(channel, index);
                if (point == null) continue;
                var source = this.blendSources.get(index);
                float weight = source.left().weight * source.right().getBlendWeight();
                if (point instanceof ConstantPoint) weight *= (1.0f - point.getPercentCompleted()) / (1.0f - release);
                Vector3f value = entry != null && point instanceof TransitionPoint transition
                        ? transition.evaluateRaw(evaluator) : point.getLerpPoint(evaluator);
                if (channel != Channel.SCALE) {
                    result.fma(weight, value);
                } else if (weight == 1.0f) {
                    result.mul(value);
                } else {
                    MathUtil.lerpAnglesInPlace(value, weight, this.scaleLerpTmp);
                    result.mul(this.scaleLerpTmp);
                }
            }
            if (entry != null) {
                if (channel == Channel.ROTATION && entry.shortestRotation) {
                    MathUtil.nlerpEulerAngles(entry.getLerpFactor(), entry.getOffsetPoint(), result, this.boneTarget.bone.getInitialRotation(), result, this.rotScratch);
                } else {
                    MathUtil.lerpValues(entry.getLerpFactor(), entry.getOffsetPoint(), result, result);
                }
            }
            return result;
        }
    }
}
