package com.elfmcys.yesstevemodel.model.cache;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class DecompressionBudgetTest {
    @Test
    void livePayloadBlocksOtherReservationsAndCloseIsIdempotent() throws Exception {
        DecompressionBudget budget = new DecompressionBudget(() -> new DecompressionBudget.Limits(8, 8));
        ModelPayload first = new ModelPayload(new byte[8], budget.reserve(8));
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch acquired = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread waiter = new Thread(() -> {
            started.countDown();
            try (var lease = budget.reserve(1)) {
                acquired.countDown();
            } catch (Throwable e) {
                failure.set(e);
            }
        });
        waiter.start();
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertFalse(acquired.await(50, TimeUnit.MILLISECONDS));
            first.close();
            first.close();
            assertThrows(IllegalStateException.class, first::data);
            assertTrue(acquired.await(5, TimeUnit.SECONDS));
        } finally {
            first.close();
            waiter.interrupt();
            waiter.join(5000);
        }
        assertFalse(waiter.isAlive());
        assertNull(failure.get());
        assertEquals(0, budget.reservedBytes());
    }

    @Test
    void cancellationStopsAWaitingReservationAndLengthsCannotOverflow() throws Exception {
        DecompressionBudget budget = new DecompressionBudget(() -> new DecompressionBudget.Limits(8, 8));
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try (var held = budget.reserve(8)) {
            Thread waiter = new Thread(() -> {
                try (var unexpected = budget.reserve(1)) {
                    fail("Reservation should wait until interrupted");
                } catch (Throwable e) {
                    failure.set(e);
                }
            });
            waiter.start();
            waiter.interrupt();
            waiter.join(5000);
            assertFalse(waiter.isAlive());
            assertInstanceOf(IllegalStateException.class, failure.get());
            assertEquals(8, budget.reservedBytes());
            assertThrows(IllegalArgumentException.class, () -> budget.reserve(Long.MAX_VALUE));
            assertThrows(IllegalArgumentException.class, () -> budget.reserve(-1));
        }
        assertEquals(0, budget.reservedBytes());
    }
}
