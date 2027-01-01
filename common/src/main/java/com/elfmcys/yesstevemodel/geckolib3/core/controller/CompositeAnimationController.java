package com.elfmcys.yesstevemodel.geckolib3.core.controller;

import com.elfmcys.yesstevemodel.client.animation.IAnimationPredicate;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationState;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.BoneTopLevelSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMap;

import java.util.List;
import java.util.function.Consumer;

public class CompositeAnimationController<T extends AnimatableEntity<?>> implements IAnimationController<T> {

    private final String name;

    private final T animatable;

    private final PredicateBasedController<T> controller;

    private final float transitionLengthTicks;

    private AnimationControllerRuntime<T> animationRuntime;

    private AnimationState builtinEntry;

    private IAnimationController<T> activeController;

    public CompositeAnimationController(T animatable, String name, float transitionLengthTicks, IAnimationPredicate<T> predicate) {
        this(animatable, name, transitionLengthTicks, predicate, false);
    }

    @Deprecated
    public CompositeAnimationController(T animatable, String name, float transitionLengthTicks, IAnimationPredicate<T> predicate, boolean deprecatedMode) {
        this.name = name;
        this.animatable = animatable;
        this.controller = new PredicateBasedController<>(animatable, name, transitionLengthTicks, predicate, deprecatedMode);
        this.transitionLengthTicks = transitionLengthTicks;
        this.activeController = this.controller;
    }

    @Override
    public String getName() {
        return this.name;
    }

    @Override
    public String getCurrentAnimation() {
        if (this.animationRuntime != null) {
            return this.animationRuntime.isBuiltinAnimation() ? "[builtin] " + this.controller.getCurrentAnimation() : this.animationRuntime.getCurrentAnimation();
        }
        return this.controller.getCurrentAnimation();
    }

    @Override
    public void init(List<BoneTopLevelSnapshot> list, Object2ReferenceMap<String, List<IValue>> object2ReferenceMap) {
        AnimationController controller = this.animatable.getAnimationEntries(this.name);
        this.controller.init(list, object2ReferenceMap);
        this.builtinEntry = null;
        if (controller != null) {
            if (this.animationRuntime == null) {
                this.animationRuntime = new AnimationControllerRuntime<>(this.animatable, this.name, this.transitionLengthTicks);
            }
            this.animationRuntime.initWithBones(list, controller);
            this.activeController = this.animationRuntime;
            return;
        }
        if (this.animationRuntime != null) {
            this.animationRuntime.reset();
            this.animationRuntime = null;
        }
        this.activeController = this.controller;
    }

    @Override
    public void process(AnimationEvent<T> event, ExpressionEvaluator<AnimationContext<?>> evaluator, boolean z) {
        if (this.animationRuntime != null) {
            this.animationRuntime.process(event, evaluator, z);
            AnimationState entry = this.animationRuntime.getBuiltinEntry();
            if (entry != null) {
                if (this.builtinEntry != entry) {
                    this.builtinEntry = entry;
                    this.controller.setInterpolator(entry.getBlendTransition().asInterpolator(), entry.isBlendViaShortestPath());
                    this.activeController = this.controller;
                }
                this.controller.process(event, evaluator, z);
                this.animationRuntime.setBuiltinFinished(this.controller.isAnimationFinished());
                return;
            }
            if (this.activeController != this.animationRuntime) {
                this.builtinEntry = null;
                this.controller.evaluateExpressions(evaluator);
                this.controller.clearAnimation();
                this.activeController = this.animationRuntime;
                return;
            }
            return;
        }
        this.controller.process(event, evaluator, z);
    }

    @Override
    public void forEachTransform(Consumer<BoneTransformProvider> consumer) {
        this.activeController.forEachTransform(consumer);
    }

    @Override
    public boolean supportsPoseResampling() {
        return getClass() == CompositeAnimationController.class && this.animationRuntime == null
                && this.controller.supportsPoseResampling();
    }

    @Override
    public void samplePose(float tick, ExpressionEvaluator<AnimationContext<?>> evaluator) {
        this.controller.samplePose(tick, evaluator);
    }

    @Override
    public boolean isDeprecatedMode() {
        return this.activeController.isDeprecatedMode();
    }

    @Override
    public void reset() {
        if (this.animationRuntime != null) {
            this.animationRuntime.reset();
            this.animationRuntime = null;
        }
        this.controller.reset();
        this.builtinEntry = null;
        this.activeController = this.controller;
    }
}
