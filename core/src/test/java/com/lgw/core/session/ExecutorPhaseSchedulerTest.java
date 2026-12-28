package com.lgw.core.session;

import com.lgw.core.testsupport.Await;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExecutorPhaseSchedulerTest {

    private final ExecutorPhaseScheduler scheduler = new ExecutorPhaseScheduler();

    @AfterEach
    void tearDown() {
        scheduler.close();
    }

    @Test
    void ticksRepeatedlyOnADaemonThread() throws InterruptedException {
        CountDownLatch ticks = new CountDownLatch(3);
        AtomicReference<Thread> thread = new AtomicReference<>();

        scheduler.schedule(() -> {
            thread.set(Thread.currentThread());
            ticks.countDown();
        }, Duration.ofMillis(10));

        assertTrue(ticks.await(5, TimeUnit.SECONDS));
        assertEquals("phase-scheduler", thread.get().getName());
        assertTrue(thread.get().isDaemon());
    }

    @Test
    void waitsOnePeriodBeforeTheFirstTick() throws InterruptedException {
        AtomicInteger ticks = new AtomicInteger();

        scheduler.schedule(ticks::incrementAndGet, Duration.ofHours(1));

        Thread.sleep(50);
        assertEquals(0, ticks.get());
    }

    @Test
    void stopsTickingOnceCancelled() throws InterruptedException {
        AtomicInteger ticks = new AtomicInteger();
        PhaseScheduler.Cancellable cancellable = scheduler.schedule(ticks::incrementAndGet, Duration.ofMillis(5));
        Await.until("first tick", () -> ticks.get() > 0);

        cancellable.cancel();
        Thread.sleep(20);
        int afterCancel = ticks.get();
        Thread.sleep(50);

        assertEquals(afterCancel, ticks.get());
    }

    @Test
    void schedulesSeveralCyclesIndependently() throws InterruptedException {
        CountDownLatch first = new CountDownLatch(2);
        CountDownLatch second = new CountDownLatch(2);
        PhaseScheduler.Cancellable cancellable = scheduler.schedule(first::countDown, Duration.ofMillis(5));
        scheduler.schedule(second::countDown, Duration.ofMillis(5));

        assertTrue(first.await(5, TimeUnit.SECONDS));
        cancellable.cancel();
        assertTrue(second.await(5, TimeUnit.SECONDS));
    }

    @Test
    void closingStopsEveryCycle() throws InterruptedException {
        AtomicInteger ticks = new AtomicInteger();
        scheduler.schedule(ticks::incrementAndGet, Duration.ofMillis(5));
        Await.until("first tick", () -> ticks.get() > 0);

        scheduler.close();
        Thread.sleep(20);
        int afterClose = ticks.get();
        Thread.sleep(50);

        assertTrue(scheduler.isClosed());
        assertEquals(afterClose, ticks.get());
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(NullPointerException.class, () -> scheduler.schedule(null, Duration.ofSeconds(1)));
        assertThrows(NullPointerException.class, () -> scheduler.schedule(() -> { }, null));
        assertThrows(IllegalArgumentException.class, () -> scheduler.schedule(() -> { }, Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> scheduler.schedule(() -> { }, Duration.ofSeconds(-1)));
    }
}
