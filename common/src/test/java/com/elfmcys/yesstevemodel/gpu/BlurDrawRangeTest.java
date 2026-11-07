package com.elfmcys.yesstevemodel.gpu;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlurDrawRangeTest {
    @Test
    void capturesSeparateCompleteDrawRangesAndSkipOnlyMarkers() {
        var boundaries = new TreeMap<Integer, String>();
        boundaries.put(0, "first");
        boundaries.put(3, "second");
        boundaries.put(4, "third");
        var operations = new ArrayList<String>();

        BlurDrawRange.execute(0, 7, boundaries,
                (start, end) -> operations.add("draw " + start + ":" + end), operations::add);

        assertEquals(List.of("first", "draw 1:3", "second", "third", "draw 5:7"), operations);
    }

    @Test
    void vanillaBeforeAndAfterBlurRangesRetainTheirOwnBoundaries() {
        var boundaries = new TreeMap<Integer, String>();
        boundaries.put(1, "first");
        boundaries.put(3, "second");
        var operations = new ArrayList<String>();

        BlurDrawRange.execute(0, 3, boundaries,
                (start, end) -> operations.add("draw " + start + ":" + end), operations::add);
        operations.add("vanilla blur");
        BlurDrawRange.execute(3, 5, boundaries,
                (start, end) -> operations.add("draw " + start + ":" + end), operations::add);

        assertEquals(List.of("draw 0:1", "first", "draw 2:3", "vanilla blur", "second", "draw 4:5"), operations);
    }

    @Test
    void emptyRangesDoNotOpenRenderPasses() {
        var operations = new ArrayList<String>();
        BlurDrawRange.execute(2, 2, new TreeMap<>(),
                (start, end) -> operations.add("draw"), value -> operations.add("capture"));
        assertEquals(List.of(), operations);
    }
}
