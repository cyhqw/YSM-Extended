package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimation;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.BoneKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.FloatValue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;

import java.util.Map;
import java.util.WeakHashMap;

/** A deliberately narrow proof of pure pose sampling and bounds for every possible pose. */
final class OffscreenPosePolicy {
    private static final ModelPose UNSUPPORTED = new ModelPose(false, Double.NaN);
    private static final Map<ModelAssembly, ModelPose> MODELS = new WeakHashMap<>();

    private OffscreenPosePolicy() { }

    /** Called on the render thread; cached values never retain their assembly keys. */
    static ModelPose modelPose(ModelAssembly assembly) {
        return MODELS.computeIfAbsent(assembly, OffscreenPosePolicy::analyze);
    }

    private static ModelPose analyze(ModelAssembly assembly) {
        var resources = assembly.getExpressionCache();
        var bundle = assembly.getAnimationBundle();
        if (!resources.getFunctions().isEmpty() || !bundle.getAnimationEntries().isEmpty()
                || resources.getEvents().values().stream().anyMatch(values -> !values.isEmpty())) {
            return UNSUPPORTED;
        }
        boolean hasRotation = false;
        boolean rotationOnly = true;
        for (Animation animation : bundle.getMainAnimations().values()) {
            if (!Float.isFinite(animation.animationLength) || animation.animationLength < 0
                    || !(animation.loop instanceof ILoopType.EDefaultLoopTypes)
                    || !literalWeight(animation.blendWeight)
                    || animation.unKnowData1 != null || animation.unKnowData2 != null
                    || !animation.customInstructionKeyframes.isEmpty() || !animation.particleKeyFrames.isEmpty()) {
                return UNSUPPORTED;
            }
            for (BoneAnimation bone : animation.boneAnimations) {
                if (!literalKeyframes(bone.rotationKeyFrames) || !literalKeyframes(bone.positionKeyFrames)
                        || !literalKeyframes(bone.scaleKeyFrames)) return UNSUPPORTED;
                hasRotation |= !bone.rotationKeyFrames.isEmpty();
                rotationOnly &= bone.positionKeyFrames.isEmpty() && bone.scaleKeyFrames.isEmpty();
            }
        }
        // Literal translations and scales are safe for identical requests, but do not prove offscreen bounds.
        double radius = hasRotation && rotationOnly ? OffscreenPoseBounds.rotationOnlyRadius(bundle.getMainModel()) : Double.NaN;
        return new ModelPose(true, radius);
    }

    private static boolean literalKeyframes(Iterable<? extends BoneKeyFrame> keyframes) {
        for (BoneKeyFrame keyframe : keyframes) {
            if (!keyframe.hasOnlyConstantValues() || !Float.isFinite(keyframe.startTick)
                    || !Float.isFinite(keyframe.totalTick) || !Float.isFinite(keyframe.endTick)
                    || keyframe.totalTick < 0) return false;
        }
        return true;
    }

    private static boolean literalWeight(IValue value) {
        return value == null || value instanceof FloatValue number
                && Float.isFinite(number.value()) && number.value() >= 0.0f && number.value() <= 1.0f;
    }

    record ModelPose(boolean reusable, double offscreenRadius) {}
}
