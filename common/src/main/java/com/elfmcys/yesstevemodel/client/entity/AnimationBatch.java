package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.util.YSMThreadPool;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;

/** One worker advances a contiguous range. A draw can consume its entity before later poses finish. */
final class AnimationBatch implements Runnable {
    private final List<? extends GeoEntity<?>> entities;
    private final int start;
    private final float partialTick;
    private final AnimationEvent<?>[] events;
    private volatile Throwable[] failures;
    private volatile int completed;

    private AnimationBatch(List<? extends GeoEntity<?>> entities, int start, int end, float partialTick) {
        this.entities = entities;
        this.start = start;
        this.partialTick = partialTick;
        this.events = new AnimationEvent<?>[end - start];
    }

    static void submit(List<? extends GeoEntity<?>> entities, int start, int end, float partialTick) {
        var batch = new AnimationBatch(entities, start, end, partialTick);
        for (int index = start; index < end; index++) {
            entities.get(index).assignBatch(batch, index - start);
        }
        try {
            YSMThreadPool.execute(batch);
        } catch (RuntimeException rejected) {
            batch.run();
        }
    }

    @Override
    public void run() {
        for (int slot = 0; slot < events.length; slot++) {
            try {
                events[slot] = entities.get(start + slot).runAsyncUpdate(partialTick);
            } catch (Throwable failure) {
                if (failures == null) failures = new Throwable[events.length];
                failures[slot] = failure;
            } finally {
                complete(slot);
            }
        }
    }

    private synchronized void complete(int slot) {
        completed = slot + 1;
        notifyAll();
    }

    AnimationEvent<?> await(int slot) {
        // Reading the completed prefix publishes both the result and the worker's bone writes.
        if (completed <= slot) awaitCompletion(slot);
        Throwable failure = failures == null ? null : failures[slot];
        if (failure instanceof CancellationException cancelled) throw cancelled;
        if (failure instanceof CompletionException wrapped) throw wrapped;
        if (failure != null) throw new CompletionException(failure);
        return events[slot];
    }

    private synchronized void awaitCompletion(int slot) {
        boolean interrupted = false;
        while (completed <= slot) {
            try {
                wait();
            } catch (InterruptedException ignored) {
                // A reset cannot touch this entity while the worker is still animating it.
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }
}
