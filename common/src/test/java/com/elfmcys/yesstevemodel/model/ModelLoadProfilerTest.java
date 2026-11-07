package com.elfmcys.yesstevemodel.model;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class ModelLoadProfilerTest {
    private final List<String> output = new ArrayList<>();
    private final AtomicLong nanos = new AtomicLong();

    private ModelLoadProfiler profiler() { return new ModelLoadProfiler(output::add, nanos::get); }
    private String log() { return String.join("", output); }

    @Test
    void buffersUntilCompletionThenKeepsOnlyFastSuccess() throws Exception {
        var trace = profiler().begin("fast-model", "catalog", "custom/fast");
        try (trace; var binding = trace.attach()) {
            try (var step = ModelLoadProfiler.step("read secret details")) {
                nanos.set(999_999_999L);
            }
            assertTrue(output.isEmpty());
            trace.success();
        }
        String log = log();
        assertTrue(log.contains("fast-model: completed successfully"));
        assertFalse(log.contains("read secret details"));
        assertFalse(log.contains("source: custom/fast"));
        assertCleared(trace);
    }

    @Test
    void exactThresholdKeepsNestedStepsInStartOrder() throws Exception {
        var trace = profiler().begin("slow-model", "client-cpu", "cache/model.ymc");
        try (trace; var binding = trace.attach()) {
            try (var outer = ModelLoadProfiler.step("outer")) {
                nanos.set(100_000_000);
                try (var inner = ModelLoadProfiler.step("inner")) {
                    nanos.set(400_000_000);
                }
                nanos.set(1_000_000_000);
            }
            trace.success();
        }
        String log = log();
        assertTrue(log.contains("slow-model: completed successfully (1000.000 ms)"));
        assertTrue(log.contains("source: cache/model.ymc"));
        assertTrue(log.contains("300.000 ms"));
        assertTrue(log.indexOf("outer") < log.indexOf("inner"));
        assertCleared(trace);
    }

    @Test
    void fastFailureRetainsStepsAndStackTrace() throws Exception {
        var trace = profiler().begin("broken", "catalog", "broken.ysm");
        try (trace; var binding = trace.attach()) {
            try (var step = ModelLoadProfiler.step("decrypt")) { nanos.set(10); }
            ModelLoadProfiler.failure(new IOException("bad payload"));
            trace.success(); // A handled inner failure must win over the outer completion.
        }
        String log = log();
        assertTrue(log.contains("broken: FAILED"));
        assertTrue(log.contains("decrypt"));
        assertTrue(log.contains("java.io.IOException: bad payload"));
        assertCleared(trace);
    }

    @Test
    void cancelledTraceIsNotReportedAsSuccessAndCloseIsIdempotent() throws Exception {
        var trace = profiler().begin("cancelled", "client-cpu", "cache");
        trace.close();
        String log = log();
        trace.close();
        assertTrue(log.contains("cancelled: CANCELLED"));
        assertEquals(log, log());
        assertCleared(trace);
    }

    @Test
    void appendsEachCompletedModelWithoutWaitingForOtherModels() throws Exception {
        var profiler = profiler();
        var pending = profiler.begin("pending", "catalog", "pending");
        try (var first = profiler.begin("first", "catalog", "first")) { first.success(); }
        assertTrue(log().contains("first: completed successfully"));
        assertFalse(log().contains("pending:"));
        pending.success();
        pending.close();
        assertTrue(log().contains("first: completed successfully"));
        assertTrue(log().contains("pending: completed successfully"));
    }

    @Test
    void unusedEntryAndUnattachedStepsDoNotOutputAnything() {
        var profiler = profiler();
        try (var step = ModelLoadProfiler.step("not attached")) {
            ModelLoadProfiler.detail("ignored");
        }
        assertTrue(output.isEmpty());
        var trace = profiler.begin("pending", "future-phase", "source");
        assertTrue(output.isEmpty());
        trace.close();
    }

    @Test
    void transfersTraceAcrossWorkersAndRestoresThreadContext() throws Exception {
        var profiler = profiler();
        var trace = profiler.begin("handoff", "client-cpu", "cache");
        try (var executor = Executors.newSingleThreadExecutor()) {
            executor.submit(() -> {
                try (var binding = trace.attach(); var step = ModelLoadProfiler.step("prepare-worker")) {
                    nanos.set(100_000_000);
                }
                ModelLoadProfiler.detail("must not leak");
            }).get();
        }
        try (trace; var binding = trace.attach()) {
            try (var step = ModelLoadProfiler.step("parse-worker")) { nanos.set(2_000_000_000); }
            trace.success();
        }
        ModelLoadProfiler.detail("must not leak");
        String log = log();
        assertTrue(log.contains("prepare-worker"));
        assertTrue(log.contains("parse-worker"));
        assertFalse(log.contains("must not leak"));
        assertCleared(trace);
    }

    @Test
    void concurrentModelsWriteWholeBlocksWithoutMixingTheirSteps() throws Exception {
        var profiler = profiler();
        try (var executor = Executors.newFixedThreadPool(4)) {
            for (int i = 0; i < 16; i++) {
                String id = "model-" + i;
                executor.submit(() -> {
                    try (var trace = profiler.begin(id, "catalog", id); var binding = trace.attach()) {
                        ModelLoadProfiler.detail("step-for-" + id);
                        trace.fail(new IOException("force detail"));
                    }
                });
            }
        }
        String log = log();
        String[] blocks = log.split("(?m)^\\[20");
        assertEquals(17, blocks.length);
        for (int i = 1; i < blocks.length; i++) {
            String block = blocks[i];
            String id = block.substring(block.indexOf("] [catalog] ") + 12, block.indexOf(": FAILED"));
            assertTrue(block.contains("step-for-" + id), block);
            assertEquals(1, block.split("step-for-", -1).length - 1);
        }
    }

    @Test
    void sinkFailureStillReleasesBufferAndIsNotRetriedOnClose() throws Exception {
        var profiler = new ModelLoadProfiler(text -> { throw new IllegalStateException("sink failed"); }, nanos::get);
        var trace = profiler.begin("model", "future-phase", "source");
        try (var binding = trace.attach()) { ModelLoadProfiler.detail("temporary data"); }
        trace.success();
        assertThrows(IllegalStateException.class, trace::close);
        assertCleared(trace);
        assertDoesNotThrow(trace::close);
    }

    private static void assertCleared(ModelLoadProfiler.Trace trace) throws Exception {
        var field = trace.getClass().getDeclaredField("entries");
        field.setAccessible(true);
        assertTrue(((List<?>) field.get(trace)).isEmpty());
    }
}
