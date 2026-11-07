package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.model.cache.DecompressionBudget;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class PriorityModelLoaderTest {
    @Test
    void singleWorkerYieldsAndReleasesMemoryBeforeCurrentModelRuns() throws Exception {
        var budget = new DecompressionBudget(() -> new DecompressionBudget.Limits(1024, 1024));
        var entered = new CountDownLatch(1);
        var releaseStage = new CountDownLatch(1);
        var currentDone = new CountDownLatch(1);
        var backgroundDone = new CountDownLatch(1);
        var allowBackgroundFinish = new CountDownLatch(1);
        AtomicInteger attempts = new AtomicInteger();
        try (var loader = new PriorityModelLoader(1)) {
            loader.submit(ModelLoadPriority.BACKGROUND, () -> {
                try (var lease = budget.reserve(1024)) {
                    if (attempts.incrementAndGet() == 1) { entered.countDown(); await(releaseStage); }
                    ModelLoadCheckpoint.check();
                    await(allowBackgroundFinish);
                }
                backgroundDone.countDown();
            });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            loader.submit(ModelLoadPriority.CURRENT, () -> {
                try (var lease = budget.reserve(1024)) { assertEquals(1024, budget.reservedBytes()); }
                currentDone.countDown();
            });
            releaseStage.countDown();
            assertTrue(currentDone.await(5, TimeUnit.SECONDS));
            assertEquals(1, backgroundDone.getCount(), "Foreground completes while unrelated work remains blocked");
            allowBackgroundFinish.countDown();
            assertTrue(backgroundDone.await(5, TimeUnit.SECONDS));
            assertEquals(0, budget.reservedBytes());
        } finally { releaseStage.countDown(); allowBackgroundFinish.countDown(); }
    }

    @Test
    void promotionChangesQueueOrderAndCancellationDoesNotAdmitWork() throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1), done = new CountDownLatch(2);
        List<String> order = new CopyOnWriteArrayList<>();
        try (var loader = new PriorityModelLoader(1)) {
            loader.submit(ModelLoadPriority.CURRENT, () -> { entered.countDown(); await(release); });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            loader.submit(ModelLoadPriority.PREVIEW, () -> { order.add("preview"); done.countDown(); });
            var selected = loader.submit(ModelLoadPriority.BACKGROUND, () -> { order.add("selected"); done.countDown(); });
            loader.submit(ModelLoadPriority.BACKGROUND, () -> order.add("cancelled")).cancel();
            selected.promote(ModelLoadPriority.CURRENT);
            selected.promote(ModelLoadPriority.BACKGROUND);
            release.countDown();
            assertTrue(done.await(5, TimeUnit.SECONDS));
            assertEquals(List.of("selected", "preview"), order);
        } finally { release.countDown(); }
    }

    @Test
    void multipleWorkersReserveForegroundCapacityDuringAnUninterruptibleStage() throws Exception {
        CountDownLatch backgroundEntered = new CountDownLatch(1), release = new CountDownLatch(1), current = new CountDownLatch(1);
        try (var loader = new PriorityModelLoader(2)) {
            loader.submit(ModelLoadPriority.PREVIEW, () -> { backgroundEntered.countDown(); await(release); ModelLoadCheckpoint.check(); });
            assertTrue(backgroundEntered.await(5, TimeUnit.SECONDS));
            loader.submit(ModelLoadPriority.BACKGROUND, () -> await(release));
            loader.submit(ModelLoadPriority.CURRENT, current::countDown);
            assertTrue(current.await(5, TimeUnit.SECONDS), "Must not wait for the native/blocked background stage");
        } finally { release.countDown(); }
    }

    private static void await(CountDownLatch latch) {
        try { assertTrue(latch.await(5, TimeUnit.SECONDS)); }
        catch (InterruptedException error) { throw new AssertionError(error); }
    }
}
