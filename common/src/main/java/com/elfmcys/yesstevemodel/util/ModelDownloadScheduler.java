package com.elfmcys.yesstevemodel.util;

import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/** Bounded chunk preparation and round-robin delivery; bandwidth waits never occupy an I/O worker. */
public final class ModelDownloadScheduler {
    public interface Transfer {
        boolean isValid();
        default boolean bandwidthLimited() { return true; }
        byte[] prepareNext() throws Exception;
        boolean send(byte[] packet);
        void failed(Exception error);
    }

    private record Prepared(Transfer transfer, byte[] packet) {}

    private final ScheduledExecutorService timer;
    private final Executor io;
    private final IntSupplier concurrency;
    private final LongSupplier bytesPerSecond;
    private final ArrayDeque<Transfer> waiting = new ArrayDeque<>();
    private final ArrayDeque<Prepared> ready = new ArrayDeque<>();
    private int preparing;
    private long generation;
    private long nextSend;
    private ScheduledFuture<?> wakeup;

    public ModelDownloadScheduler(ScheduledExecutorService timer, Executor io,
                                  IntSupplier concurrency, LongSupplier bytesPerSecond) {
        this.timer = timer;
        this.io = io;
        this.concurrency = concurrency;
        this.bytesPerSecond = bytesPerSecond;
    }

    public synchronized void submit(Transfer transfer) {
        waiting.addLast(transfer);
        prepare();
    }

    public synchronized void clear() {
        generation++;
        waiting.clear();
        ready.clear();
        nextSend = 0;
        if (wakeup != null) wakeup.cancel(false);
        wakeup = null;
    }

    private void prepare() {
        int limit = Math.max(1, concurrency.getAsInt());
        while (preparing < limit && !waiting.isEmpty()) {
            Transfer transfer = waiting.removeFirst();
            if (!transfer.isValid()) continue;
            preparing++;
            long submittedGeneration = generation;
            try {
                io.execute(() -> {
                    byte[] packet = null;
                    Exception failure = null;
                    try {
                        if (transfer.isValid()) packet = transfer.prepareNext();
                    } catch (Exception error) {
                        failure = error;
                    }
                    complete(transfer, packet, failure, submittedGeneration);
                });
            } catch (RejectedExecutionException error) {
                preparing--;
                transfer.failed(error);
            }
        }
    }

    private synchronized void complete(Transfer transfer, byte[] packet, Exception failure, long submittedGeneration) {
        preparing--;
        if (submittedGeneration == generation && transfer.isValid()) {
            if (failure != null) transfer.failed(failure);
            else if (packet != null) {
                if (transfer.bandwidthLimited()) ready.addLast(new Prepared(transfer, packet));
                else {
                    try {
                        if (transfer.send(packet)) waiting.addLast(transfer);
                    } catch (Exception error) { transfer.failed(error); }
                }
            }
        }
        prepare();
        schedule();
    }

    private void schedule() {
        if (wakeup != null || ready.isEmpty()) return;
        wakeup = timer.schedule(this::deliver, Math.max(0, nextSend - System.nanoTime()), TimeUnit.NANOSECONDS);
    }

    private synchronized void deliver() {
        wakeup = null;
        while (!ready.isEmpty()) {
            Prepared chunk = ready.removeFirst();
            Transfer transfer = chunk.transfer();
            if (!transfer.isValid()) continue;
            try {
                if (transfer.send(chunk.packet())) {
                    long nanos = Math.max(1, chunk.packet().length * 1_000_000_000L / Math.max(1, bytesPerSecond.getAsLong()));
                    nextSend = System.nanoTime() + nanos;
                    // This transfer rejoins at the end only after its one prepared chunk is sent.
                    waiting.addLast(transfer);
                }
            } catch (Exception error) {
                transfer.failed(error);
            }
            break;
        }
        prepare();
        schedule();
    }
}
