package com.elfmcys.yesstevemodel.geckolib3.util;

import java.util.List;

/** Per-controller cursor over an immutable, shareable table of interval ends. */
public class InterpolationLookup<T> {
    private static final int FORWARD_SCAN_LIMIT = 4;
    private final Timeline<T> timeline;
    private int currentIndex;
    private float currentStart;
    private float currentEnd;

    @FunctionalInterface
    public interface FrameTimeProvider<T> {
        float apply(T frame);
    }

    public static final class Timeline<T> {
        private final List<T> keyframes;
        private final float startTime;
        private final float[] ends;
        private final boolean ordered;

        public Timeline(List<T> keyframes, float startTime, FrameTimeProvider<T> provider) {
            if (keyframes.isEmpty() || Float.isNaN(startTime)) {
                throw new IllegalArgumentException("An interpolation timeline needs a valid start and keyframes");
            }
            this.keyframes = List.copyOf(keyframes);
            this.startTime = startTime;
            this.ends = new float[keyframes.size()];
            float previous = startTime;
            boolean ordered = true;
            for (int i = 0; i < ends.length; i++) {
                float end = provider.apply(this.keyframes.get(i));
                if (Float.isNaN(end)) throw new IllegalArgumentException("Invalid keyframe interval end");
                if (end < previous) ordered = false;
                ends[i] = end;
                previous = end;
            }
            this.ordered = ordered;
        }

        public InterpolationLookup<T> newCursor() {
            return new InterpolationLookup<>(this);
        }
    }

    public InterpolationLookup(List<T> keyframes, float startTime, FrameTimeProvider<T> provider) {
        this(new Timeline<>(keyframes, startTime, provider));
    }

    public InterpolationLookup(Timeline<T> timeline) {
        this.timeline = timeline;
        float first = timeline.ends[0], last = getEndTime();
        if (timeline.startTime > first || timeline.startTime > last || first > last) {
            throw new IllegalArgumentException("Invalid interpolation bounds");
        }
        select(0);
    }

    public T getAtTime(float time) {
        if (Float.isNaN(time)) throw new IllegalArgumentException("Invalid interpolation time");
        if (timeline.ends.length == 1) return timeline.keyframes.getFirst();
        if (time < currentStart) {
            // Preserve reset-to-first behavior at and before the first interval's end.
            select(0);
            if (time < currentEnd || time == currentStart || currentEnd == getEndTime()) {
                return timeline.keyframes.getFirst();
            }
            return findForward(time);
        }
        // Exact lower endpoints belong to the current interval, including zero-length intervals.
        if (time == currentStart || time < currentEnd || currentEnd == getEndTime()) {
            return timeline.keyframes.get(currentIndex);
        }
        return findForward(time);
    }

    private T findForward(float time) {
        if (time >= getEndTime()) {
            int last = timeline.ends.length - 1;
            if (timeline.ends[last - 1] > timeline.ends[last]) {
                throw new IllegalArgumentException("Descending keyframe interval ends");
            }
            return select(last);
        }
        if (!timeline.ordered) return findUnordered(time);
        int first = currentIndex + 1;
        int scanEnd = Math.min(timeline.ends.length, first + FORWARD_SCAN_LIMIT);
        for (int i = first; i < scanEnd; i++) {
            if (time < timeline.ends[i]) return select(i);
        }
        // Upper bound: equality skips repeated ends just as the original forward scan did.
        int low = scanEnd, high = timeline.ends.length - 1;
        while (low < high) {
            int middle = low + (high - low) / 2;
            if (time < timeline.ends[middle]) high = middle;
            else low = middle + 1;
        }
        return select(low);
    }

    /** Binary-origin data keeps its authored order and the legacy checks at the crossed interval. */
    private T findUnordered(float time) {
        float previous = currentEnd;
        for (int i = currentIndex + 1; i < timeline.ends.length; i++) {
            float end = timeline.ends[i];
            if (previous > end) throw new IllegalArgumentException("Descending keyframe interval ends");
            if (time < end) return select(i);
            previous = end;
        }
        throw new IllegalArgumentException("No interpolation interval");
    }

    private T select(int index) {
        currentIndex = index;
        currentStart = index == 0 ? timeline.startTime : timeline.ends[index - 1];
        currentEnd = timeline.ends[index];
        return timeline.keyframes.get(index);
    }

    public float getStartTime() {
        return timeline.startTime;
    }

    public T getFirst() {
        return timeline.keyframes.getFirst();
    }

    public float getEndTime() {
        return timeline.ends[timeline.ends.length - 1];
    }
}
