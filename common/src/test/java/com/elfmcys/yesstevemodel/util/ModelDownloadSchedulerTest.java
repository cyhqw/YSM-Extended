package com.elfmcys.yesstevemodel.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;

class ModelDownloadSchedulerTest {
    @Test
    void bandwidthWaitDoesNotHoldWorkersAndTransfersTakeTurns() throws Exception {
        var timer = Executors.newSingleThreadScheduledExecutor();
        ArrayDeque<Runnable> reads = new ArrayDeque<>();
        List<Integer> sent = java.util.Collections.synchronizedList(new ArrayList<>());
        CountDownLatch firstSent = new CountDownLatch(1);
        var scheduler = new ModelDownloadScheduler(timer, reads::add, () -> 2, () -> 1L);
        try {
            for (int id = 1; id <= 2; id++) {
                int player = id;
                scheduler.submit(new ModelDownloadScheduler.Transfer() {
                    public boolean isValid() { return true; }
                    public byte[] prepareNext() { return new byte[100]; }
                    public boolean send(byte[] packet) { sent.add(player); firstSent.countDown(); return true; }
                    public void failed(Exception error) { fail(error); }
                });
            }
            assertEquals(2, reads.size());
            reads.removeFirst().run();
            reads.removeFirst().run();
            assertTrue(firstSent.await(2, TimeUnit.SECONDS));
            // 100 seconds of bandwidth debt does not occupy the timer or a preparation worker.
            CountDownLatch control = new CountDownLatch(1);
            timer.execute(control::countDown);
            assertTrue(control.await(2, TimeUnit.SECONDS));
            assertEquals(List.of(1), sent);
            scheduler.clear();
            assertTrue(reads.size() <= 1, "At most one next chunk is prepared for the sending transfer");
        } finally {
            scheduler.clear();
            timer.shutdownNow();
        }
    }

    @Test
    void latePreparationCannotPublishAfterCancellation() throws Exception {
        var timer = Executors.newSingleThreadScheduledExecutor();
        ArrayDeque<Runnable> reads = new ArrayDeque<>();
        var scheduler = new ModelDownloadScheduler(timer, reads::add, () -> 1, () -> Long.MAX_VALUE);
        try {
            scheduler.submit(new ModelDownloadScheduler.Transfer() {
                public boolean isValid() { return true; }
                public byte[] prepareNext() { return new byte[1]; }
                public boolean send(byte[] packet) { fail("Cancelled generation sent a late packet"); return false; }
                public void failed(Exception error) { fail(error); }
            });
            scheduler.clear();
            reads.removeFirst().run();
            CountDownLatch drained = new CountDownLatch(1);
            timer.execute(drained::countDown);
            assertTrue(drained.await(2, TimeUnit.SECONDS));
        } finally {
            timer.shutdownNow();
        }
    }
}
