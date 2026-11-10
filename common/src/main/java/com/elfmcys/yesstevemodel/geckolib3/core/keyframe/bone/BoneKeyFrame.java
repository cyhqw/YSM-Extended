package com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone;

import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import org.joml.Vector3f;

public abstract class BoneKeyFrame {

    private static final float ENDPOINT_EPSILON = 0.00001f;

    public final float startTick;
    public final float totalTick;
    public final float endTick;
    public final Vector3v beginPoint;

    public BoneKeyFrame(float startTick, float totalTick, Vector3v beginPoint) {
        this.startTick = startTick;
        this.totalTick = totalTick;
        this.endTick = startTick + totalTick;
        this.beginPoint = beginPoint;
    }

    public Vector3f evaluate(ExpressionEvaluator<?> evaluator, float percentCompleted) {
        return evaluate(evaluator, percentCompleted, new Vector3f());
    }

    public abstract Vector3f evaluate(ExpressionEvaluator<?> evaluator, float percentCompleted, Vector3f target);

    /** Unknown keyframe implementations retain the normal animation path. */
    public boolean hasOnlyConstantValues() {
        return false;
    }

    public float getStartTick() {
        return this.startTick;
    }

    public float getTotalTick() {
        return this.totalTick;
    }

    public float getEndTick() {
        return this.endTick;
    }

    // Snap normalized progress near endpoints; the end branch also selects the keyframe's post value.
    public static boolean isBegin(float percentCompleted) {
        return percentCompleted < ENDPOINT_EPSILON;
    }

    public static boolean isEnd(float percentCompleted) {
        return percentCompleted > 1.0f - ENDPOINT_EPSILON;
    }
}
