package com.elfmcys.yesstevemodel.util;

import org.jetbrains.annotations.Nullable;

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
    public interface Transfer extends AutoCloseable {
        boolean isValid();
        default boolean bandwidthLimited() { return true; }
        default boolean timedOut() { return false; }
        byte[] prepareNext() throws Exception;
        /** A null packet asks the transfer to report the current model's timeout and advance its batch. */
        boolean send(@Nullable byte[] packet) throws Exception;
        void failed(Exception error);
        @Override default void close() {}
    }

    private record Prepared(Transfer transfer, byte[] packet) {}

    private final ScheduledExecutorService timer;
    private final Executor io;
    private final IntSupplier concurrency;
    private final LongSupplier bytesPerSecond;
    private final ArrayDeque<Transfer> waiting = new ArrayDeque<>();
    private final ArrayDeque<Prepared> ready = new ArrayDeque<>();
    private int preparing;
    private volatile long generation;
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
        waiting.forEach(Transfer::close);
        ready.forEach(chunk -> chunk.transfer().close());
        waiting.clear();
        ready.clear();
        nextSend = 0;
        if (wakeup != null) wakeup.cancel(false);
        wakeup = null;
    }

    /** In-flight preparations retain exclusive ownership until complete() rechecks their generation. */
    public synchronized void cancelInvalid() {
        waiting.removeIf(ModelDownloadScheduler::discardInvalid);
        ready.removeIf(chunk -> discardInvalid(chunk.transfer()));
    }

    public synchronized void expire() {
        if (ready.isEmpty() && waiting.isEmpty()) return;
        long currentGeneration = generation;
        var expired = new ArrayDeque<Transfer>();
        // Detach both queues before sending. A send can reenter the scheduler or queue the next model.
        ready.removeIf(chunk -> collectExpired(chunk.transfer(), expired));
        waiting.removeIf(transfer -> collectExpired(transfer, expired));
        for (Transfer transfer : expired) {
            if (generation != currentGeneration || !transfer.isValid()) transfer.close();
            else send(transfer, null);
        }
        prepare();
    }

    private static boolean collectExpired(Transfer transfer, ArrayDeque<Transfer> expired) {
        if (!transfer.timedOut()) return false;
        expired.addLast(transfer);
        return true;
    }

    private static boolean discardInvalid(Transfer transfer) {
        if (transfer.isValid()) return false;
        transfer.close();
        return true;
    }

    private static void fail(Transfer transfer, Exception error) {
        try {
            transfer.failed(error);
        } finally {
            transfer.close();
        }
    }

    private void prepare() {
        if (waiting.isEmpty()) return;
        int limit = Math.max(1, concurrency.getAsInt());
        while (preparing < limit && !waiting.isEmpty()) {
            Transfer transfer = waiting.removeFirst();
            if (discardInvalid(transfer)) continue;
            preparing++;
            long submittedGeneration = generation;
            try {
                io.execute(() -> {
                    byte[] packet = null;
                    Exception failure = null;
                    try {
                        if (submittedGeneration == generation && transfer.isValid() && !transfer.timedOut()) {
                            packet = transfer.prepareNext();
                        }
                    } catch (Exception error) {
                        failure = error;
                    }
                    complete(transfer, packet, failure, submittedGeneration);
                });
            } catch (RejectedExecutionException error) {
                preparing--;
                fail(transfer, error);
            }
        }
    }

    private synchronized void complete(Transfer transfer, byte[] packet, Exception failure, long submittedGeneration) {
        preparing--;
        if (submittedGeneration != generation || !transfer.isValid()) transfer.close();
        else if (failure != null) fail(transfer, failure);
        else if (transfer.timedOut()) send(transfer, null);
        else if (packet == null) transfer.close();
        else if (transfer.bandwidthLimited()) ready.addLast(new Prepared(transfer, packet));
        else send(transfer, packet);
        prepare();
        schedule();
    }

    private boolean send(Transfer transfer, @Nullable byte[] packet) {
        long sendingGeneration = generation;
        boolean sent;
        try {
            sent = transfer.send(packet) && sendingGeneration == generation;
        } catch (Exception error) {
            fail(transfer, error);
            return false;
        }
        if (sent && transfer.isValid()) waiting.addLast(transfer);
        else transfer.close();
        return sent;
    }

    private void schedule() {
        if (wakeup != null || ready.isEmpty()) return;
        long scheduledGeneration = generation;
        try {
            wakeup = timer.schedule(() -> deliver(scheduledGeneration), Math.max(0, nextSend - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (RejectedExecutionException error) {
            while (!ready.isEmpty()) fail(ready.removeFirst().transfer(), error);
        }
    }

    private synchronized void deliver(long scheduledGeneration) {
        if (scheduledGeneration != generation) return;
        wakeup = null;
        while (!ready.isEmpty()) {
            Prepared chunk = ready.removeFirst();
            Transfer transfer = chunk.transfer();
            if (discardInvalid(transfer)) continue;
            if (send(transfer, chunk.packet())) {
                long nanos = Math.max(1, chunk.packet().length * 1_000_000_000L / Math.max(1, bytesPerSecond.getAsLong()));
                nextSend = System.nanoTime() + nanos;
            }
            break;
        }
        prepare();
        schedule();
    }
}
