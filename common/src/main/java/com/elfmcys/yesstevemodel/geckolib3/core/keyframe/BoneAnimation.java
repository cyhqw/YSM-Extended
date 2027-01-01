package com.elfmcys.yesstevemodel.geckolib3.core.keyframe;

import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.BoneKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.util.InterpolationLookup;

import java.util.List;

public class BoneAnimation {

    public final String boneName;

    public final int boneId;

    public final List<BoneKeyFrame> rotationKeyFrames;

    public final List<BoneKeyFrame> positionKeyFrames;

    public final List<BoneKeyFrame> scaleKeyFrames;

    private final InterpolationLookup.Timeline<BoneKeyFrame> rotationTimeline;
    private final InterpolationLookup.Timeline<BoneKeyFrame> positionTimeline;
    private final InterpolationLookup.Timeline<BoneKeyFrame> scaleTimeline;

    public BoneAnimation(String boneName, List<BoneKeyFrame> rotationKeyFrames, List<BoneKeyFrame> positionKeyFrames, List<BoneKeyFrame> scaleKeyFrames) {
        this.boneName = boneName;
        this.boneId = StringPool.computeIfAbsent(boneName);
        this.rotationKeyFrames = List.copyOf(rotationKeyFrames);
        this.positionKeyFrames = List.copyOf(positionKeyFrames);
        this.scaleKeyFrames = List.copyOf(scaleKeyFrames);
        this.rotationTimeline = timeline(this.rotationKeyFrames);
        this.positionTimeline = timeline(this.positionKeyFrames);
        this.scaleTimeline = timeline(this.scaleKeyFrames);
    }

    private static InterpolationLookup.Timeline<BoneKeyFrame> timeline(List<BoneKeyFrame> frames) {
        return frames.isEmpty() ? null : new InterpolationLookup.Timeline<>(frames, 0.0f, BoneKeyFrame::getEndTick);
    }

    public InterpolationLookup<BoneKeyFrame> rotationCursor() {
        return rotationTimeline == null ? null : rotationTimeline.newCursor();
    }

    public InterpolationLookup<BoneKeyFrame> positionCursor() {
        return positionTimeline == null ? null : positionTimeline.newCursor();
    }

    public InterpolationLookup<BoneKeyFrame> scaleCursor() {
        return scaleTimeline == null ? null : scaleTimeline.newCursor();
    }
}
