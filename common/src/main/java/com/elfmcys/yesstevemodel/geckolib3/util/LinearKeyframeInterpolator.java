package com.elfmcys.yesstevemodel.geckolib3.util;

import it.unimi.dsi.fastutil.objects.ReferenceArrayList;

import java.util.TreeMap;

public class LinearKeyframeInterpolator implements IInterpolable {

    private final InterpolationLookup.Timeline<Segment> timeline;

    private final InterpolationLookup<Segment> lookup;

    //"blend_transition": {
    //	"0.0": 1,
    //	"0.01": 0.896,
    //	"0.02": 0.648,
    //	"0.03": 0.352,
    //	"0.04": 0.104,
    //	"0.05": 0
    //}
    // keys=[0.0, 0.01, 0.02, 0.03, 0.04, 0.05]
    // values=[1.0, 0.896, 0.648, 0.352, 0.104, 0.0]
    public LinearKeyframeInterpolator(float[] keys, float[] values) {
        if (keys.length != values.length) throw new IllegalArgumentException("Mismatched blend curve keys and weights");
        var points = new TreeMap<Float, Float>();
        for (int index = 0; index < keys.length; index++) {
            float tick = keys[index] * 20.0f;
            if (Float.isFinite(tick) && tick >= 0.0f && Float.isFinite(values[index])) {
                points.put(tick, 1.0f - values[index]);
            }
        }
        ReferenceArrayList<Segment> segmentList = new ReferenceArrayList<>(Math.max(1, points.size() - 1));
        if (points.isEmpty()) {
            segmentList.add(new Segment(0.0f, 0.0f, 1.0f, 1.0f));
        } else {
            var iterator = points.entrySet().iterator();
            var previous = iterator.next();
            if (!iterator.hasNext()) segmentList.add(new Segment(0.0f, previous.getKey(), previous.getValue(), previous.getValue()));
            while (iterator.hasNext()) {
                var next = iterator.next();
                segmentList.add(new Segment(previous.getKey(), next.getKey(), previous.getValue(), next.getValue()));
                previous = next;
            }
        }

        this.timeline = new InterpolationLookup.Timeline<>(segmentList, 0.0f, controlPoint -> controlPoint.endTime);
        this.lookup = timeline.newCursor();
    }

    private LinearKeyframeInterpolator(InterpolationLookup.Timeline<Segment> timeline) {
        this.timeline = timeline;
        this.lookup = timeline.newCursor();
    }

    @Override
    public float interpolate(float time) {
        Segment segment = this.lookup.getAtTime(time);
        if (time <= segment.startTime) {
            return segment.startValue;
        }
        if (time >= segment.endTime) {
            return segment.startValue + segment.valueDelta;
        }

        // 分段线性插值计算
        return segment.startValue + (segment.valueDelta * ((time - segment.startTime) / segment.duration));
    }

    @Override
    public float getProgress() {
        return this.lookup.getEndTime();
    }

    @Override
    public LinearKeyframeInterpolator asInterpolator() {
        return new LinearKeyframeInterpolator(this.timeline);
    }

    private static class Segment {

        public final float startTime;

        public final float duration;

        public final float endTime;

        public final float startValue;

        public final float valueDelta;

        public Segment(float startTime, float endTime, float startValue, float endValue) {
            this.startTime = startTime;
            this.endTime = endTime;
            this.duration = endTime - startTime;
            this.startValue = startValue;
            this.valueDelta = endValue - startValue;
        }
    }
}
