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
    private static final Map<ModelAssembly, Double> RADII = new WeakHashMap<>();

    private OffscreenPosePolicy() { }

    /** Called on the render thread; cached values never retain their assembly keys. */
    static double radius(ModelAssembly assembly) {
        return RADII.computeIfAbsent(assembly, OffscreenPosePolicy::analyze);
    }

    private static double analyze(ModelAssembly assembly) {
        var resources = assembly.getExpressionCache();
        var bundle = assembly.getAnimationBundle();
        if (!resources.getFunctions().isEmpty() || !bundle.getAnimationEntries().isEmpty()
                || resources.getEvents().values().stream().anyMatch(values -> !values.isEmpty())) {
            return Double.NaN;
        }
        boolean hasRotation = false;
        for (Animation animation : bundle.getMainAnimations().values()) {
            if (!Float.isFinite(animation.animationLength) || animation.animationLength < 0
                    || !(animation.loop instanceof ILoopType.EDefaultLoopTypes)
                    || !literalWeight(animation.blendWeight)
                    || animation.unKnowData1 != null || animation.unKnowData2 != null
                    || !animation.customInstructionKeyframes.isEmpty() || !animation.particleKeyFrames.isEmpty()) {
                return Double.NaN;
            }
            for (BoneAnimation bone : animation.boneAnimations) {
                // Rotations preserve distance. Arbitrary position/scale expressions,
                // physics and custom interpolation implementations are not certified.
                if (!bone.positionKeyFrames.isEmpty() || !bone.scaleKeyFrames.isEmpty()) return Double.NaN;
                for (BoneKeyFrame keyframe : bone.rotationKeyFrames) {
                    if (!keyframe.hasOnlyConstantValues() || !Float.isFinite(keyframe.startTick)
                            || !Float.isFinite(keyframe.totalTick) || !Float.isFinite(keyframe.endTick)
                            || keyframe.totalTick < 0) return Double.NaN;
                    hasRotation = true;
                }
            }
        }
        return hasRotation ? OffscreenPoseBounds.rotationOnlyRadius(bundle.getMainModel()) : Double.NaN;
    }

    private static boolean literalWeight(IValue value) {
        return value == null || value instanceof FloatValue number
                && Float.isFinite(number.value()) && number.value() >= 0.0f && number.value() <= 1.0f;
    }
}
