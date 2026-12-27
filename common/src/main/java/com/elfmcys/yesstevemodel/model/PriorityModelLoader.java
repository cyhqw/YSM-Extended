package com.elfmcys.yesstevemodel.model;

import java.util.*;
import java.util.concurrent.CancellationException;

/** Queues only requests. A worker owns reading, decompression and building until release. */
public final class PriorityModelLoader implements AutoCloseable {
    private final NavigableSet<Job> waiting = new TreeSet<>(Comparator.comparing(Job::priority)
            .thenComparingLong(job -> job.order));
    private final Set<Job> running = new HashSet<>();
    private final int workers;
    private boolean closed;
    private long sequence;

    public final class Job {
        private volatile ModelLoadPriority priority;
        private final Runnable work;
        private final long order;
        private volatile boolean cancelled;
        private Job(ModelLoadPriority priority, Runnable work) {
            this.priority = priority; this.work = work; this.order = sequence++;
        }
        public ModelLoadPriority priority() { return priority; }
        public boolean cancelled() { return cancelled; }
        public void promote(ModelLoadPriority next) {
            synchronized (PriorityModelLoader.this) {
                if (next.ordinal() >= priority.ordinal() || cancelled) return;
                boolean queued = waiting.remove(this);
                priority = next;
                if (queued) waiting.add(this);
                PriorityModelLoader.this.notifyAll();
            }
        }
        public void cancel() {
            synchronized (PriorityModelLoader.this) {
                cancelled = true;
                waiting.remove(this);
                PriorityModelLoader.this.notifyAll();
            }
        }
        private void checkpoint() {
            synchronized (PriorityModelLoader.this) {
                if (cancelled || closed) throw new CancellationException();
                if ((!waiting.isEmpty() && waiting.first().priority.ordinal() < priority.ordinal()) || higherRunning(priority))
                    throw new Yield();
            }
        }
    }

    private static final class Yield extends CancellationException {}

    private boolean higherRunning(ModelLoadPriority priority) {
        for (Job job : running) if (job.priority.ordinal() < priority.ordinal()) return true;
        return false;
    }

    public PriorityModelLoader(int workers) {
        this.workers = workers;
        for (int i = 0; i < workers; i++) {
            Thread thread = new Thread(this::loop, "YSM-Model-Worker-" + i);
            thread.setDaemon(true);
            thread.start();
        }
    }

    public synchronized Job submit(ModelLoadPriority priority, Runnable work) {
        Job job = new Job(priority, work);
        waiting.add(job);
        notifyAll();
        return job;
    }

    private synchronized Job take() throws InterruptedException {
        while (!closed) {
            if (!waiting.isEmpty()) {
                Job next = waiting.first();
                boolean reserved = workers > 1 && next.priority != ModelLoadPriority.CURRENT && running.size() >= workers - 1;
                if (!reserved && !higherRunning(next.priority)) {
                    waiting.pollFirst();
                    running.add(next);
                    return next;
                }
            }
            wait();
        }
        return null;
    }

    private void loop() {
        try {
            Job job;
            while ((job = take()) != null) {
                boolean retry = false;
                ModelLoadCheckpoint.install(job::checkpoint);
                try {
                    ModelLoadCheckpoint.check();
                    job.work.run();
                } catch (Yield yield) {
                    retry = true;
                } catch (CancellationException cancelled) {
                    // The owning request releases its payload and textures while unwinding.
                } finally {
                    ModelLoadCheckpoint.clear();
                    synchronized (this) {
                        running.remove(job);
                        if (retry && !job.cancelled && !closed) waiting.add(job);
                        notifyAll();
                    }
                }
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    @Override public synchronized void close() {
        closed = true;
        waiting.forEach(job -> job.cancelled = true);
        waiting.clear();
        running.forEach(job -> job.cancelled = true);
        notifyAll();
    }
}
