package com.elfmcys.yesstevemodel.client.wheel;

import java.util.List;
import java.util.Objects;

public record WheelPreset(String name, List<Step> steps, Action action) {
    public record Action(String category, String key) {
        public Action { Objects.requireNonNull(category); Objects.requireNonNull(key); }
    }
    public enum Op { ON, OFF, TOGGLE, RADIO, RANGE }
    public record Step(String group, String control, Op op, String choice, double value) {
        public Step {
            Objects.requireNonNull(group); Objects.requireNonNull(control); Objects.requireNonNull(op);
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Invalid wheel value");
        }
    }
    public static final WheelPreset EMPTY = new WheelPreset("", List.of(), null);
    public WheelPreset { name = Objects.requireNonNullElse(name, ""); steps = List.copyOf(steps); }
    public boolean empty() { return steps.isEmpty() && action == null; }
}
