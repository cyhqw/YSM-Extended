package com.elfmcys.yesstevemodel.gpu;

import java.util.NavigableMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class BlurDrawRange {
    private BlurDrawRange() {}

    /** Each draw callback must close its pass before returning to a capture callback. */
    public static <T> void execute(int start, int end, NavigableMap<Integer, T> boundaries,
                                  BiConsumer<Integer, Integer> draw, Consumer<T> capture) {
        int cursor = start;
        for (var entry : boundaries.subMap(start, true, end, false).entrySet()) {
            int marker = entry.getKey();
            if (cursor < marker) draw.accept(cursor, marker);
            capture.accept(entry.getValue());
            cursor = marker + 1;
        }
        if (cursor < end) draw.accept(cursor, end);
    }
}
