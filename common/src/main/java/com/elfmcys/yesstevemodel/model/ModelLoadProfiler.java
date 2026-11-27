package com.elfmcys.yesstevemodel.model;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Explicit, scene-independent timing log entry point. No loading hooks, configuration or file IO.
 * A caller supplies the output sink and owns when a trace starts and completes.
 * Successful traces below one second emit only a summary; slower, failed and cancelled traces
 * retain the steps. Step times are inclusive wall-clock times, not additive CPU times.
 */
public final class ModelLoadProfiler {
    private static final long SLOW_NANOS = 1_000_000_000L;
    private static final ThreadLocal<Trace> CURRENT = new ThreadLocal<>();
    private static final Step NO_STEP = new Step(null, "", 0, 0);
    private final Consumer<String> output;
    private final LongSupplier clock;
    private final boolean keepFastSteps;

    /** The sink receives one complete record per trace; sink exceptions propagate to the caller. */
    public ModelLoadProfiler(Consumer<String> output) {
        this(output, System::nanoTime, false);
    }

    /** Benchmarks can retain stages even when a small model completes below one second. */
    public ModelLoadProfiler(Consumer<String> output, boolean keepFastSteps) {
        this(output, System::nanoTime, keepFastSteps);
    }

    ModelLoadProfiler(Consumer<String> output, LongSupplier clock) {
        this(output, clock, false);
    }

    private ModelLoadProfiler(Consumer<String> output, LongSupplier clock, boolean keepFastSteps) {
        this.output = Objects.requireNonNull(output);
        this.clock = Objects.requireNonNull(clock);
        this.keepFastSteps = keepFastSteps;
    }

    /** Use attach() around timed work, mark success or failure, and close the trace to emit and clear it. */
    public Trace begin(String modelId, String phase, String source) {
        return new Trace(this, modelId, phase, source, clock.getAsLong());
    }

    public static Step step(String name) {
        Trace trace = CURRENT.get();
        return trace == null || trace.finished ? NO_STEP : trace.openStep(name);
    }

    public static void detail(String message) {
        Trace trace = CURRENT.get();
        if (trace != null && !trace.finished) trace.add(message, trace.owner.clock.getAsLong(), 0, trace.depth);
    }

    public static void duration(String name, long started, long ended) {
        Trace trace = CURRENT.get();
        if (trace != null && !trace.finished) trace.add(name, started, ended - started, trace.depth);
    }

    public static void failure(Throwable error) {
        Trace trace = CURRENT.get();
        if (trace != null) trace.fail(error);
    }

    public static void success() {
        Trace trace = CURRENT.get();
        if (trace != null) trace.success();
    }

    private synchronized void append(String text) {
        output.accept(text);
    }

    public static final class Trace implements AutoCloseable {
        private final ModelLoadProfiler owner;
        private final String modelId, phase, source;
        private final long started;
        private final List<Entry> entries = new ArrayList<>();
        private int depth;
        private boolean successful, finished;
        private String failure;

        private Trace(ModelLoadProfiler owner, String modelId, String phase, String source, long started) {
            this.owner = owner;
            this.modelId = modelId;
            this.phase = phase;
            this.source = source;
            this.started = started;
        }

        /** Attach only while executing; a trace may move between workers but must not be used concurrently. */
        public Binding attach() {
            Trace previous = CURRENT.get();
            CURRENT.set(this);
            return new Binding(previous);
        }

        private Step openStep(String name) {
            return new Step(this, name, owner.clock.getAsLong(), depth++);
        }

        private void add(String name, long start, long duration, int depth) {
            entries.add(new Entry(start - started, duration, depth, name, Thread.currentThread().getName()));
        }

        public void success() { if (!finished) successful = true; }

        public void fail(Throwable error) {
            if (finished || failure != null) return;
            StringWriter stack = new StringWriter();
            error.printStackTrace(new PrintWriter(stack));
            failure = stack.toString();
        }

        @Override
        public void close() {
            if (finished) return;
            long elapsed = owner.clock.getAsLong() - started;
            finished = true;
            try {
                String status = failure != null ? "FAILED" : successful ? "completed successfully" : "CANCELLED";
                String summary = String.format(Locale.ROOT, "[%s] [%s] %s: %s (%.3f ms)%n",
                        LocalDateTime.now(), phase, modelId, status, elapsed / 1_000_000.0);
                if (!owner.keepFastSteps && successful && failure == null && elapsed < SLOW_NANOS) {
                    owner.append(summary);
                    return;
                }
                StringBuilder output = new StringBuilder(summary).append("  source: ").append(source).append('\n');
                entries.sort(Comparator.comparingLong(Entry::offset));
                for (Entry entry : entries) {
                    output.append(String.format(Locale.ROOT, "  +%10.3f ms | %10.3f ms | [%s] %s%s%n",
                            entry.offset / 1_000_000.0, entry.duration / 1_000_000.0,
                            entry.thread, "  ".repeat(entry.depth), entry.name));
                }
                if (failure != null) output.append(failure);
                owner.append(output.append('\n').toString());
            } finally {
                entries.clear();
                failure = null;
            }
        }
    }

    private record Entry(long offset, long duration, int depth, String name, String thread) { }

    public static final class Binding implements AutoCloseable {
        private final Trace previous;
        private Binding(Trace previous) { this.previous = previous; }
        @Override public void close() {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    public static final class Step implements AutoCloseable {
        private final Trace trace;
        private final String name;
        private final long started;
        private final int depth;
        private boolean closed;
        private Step(Trace trace, String name, long started, int depth) {
            this.trace = trace;
            this.name = name;
            this.started = started;
            this.depth = depth;
        }
        @Override public void close() {
            if (trace == null || closed) return;
            closed = true;
            trace.depth--;
            if (!trace.finished) trace.add(name, started, trace.owner.clock.getAsLong() - started, depth);
        }
    }
}
