package com.lgw.core.session;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * {@link PhaseScheduler} backed by a single shared daemon thread ({@code phase-scheduler}).
 *
 * <p>The ticks only enqueue work in the game sessions, so one thread is enough for every game.
 */
public final class ExecutorPhaseScheduler implements PhaseScheduler, AutoCloseable {

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "phase-scheduler");
        thread.setDaemon(true);
        return thread;
    });

    @Override
    public Cancellable schedule(Runnable tick, Duration period) {
        Objects.requireNonNull(tick, "tick");
        if (!period.isPositive()) {
            throw new IllegalArgumentException("period must be strictly positive: " + period);
        }
        long nanos = period.toNanos();
        ScheduledFuture<?> future = executor.scheduleAtFixedRate(tick, nanos, nanos, TimeUnit.NANOSECONDS);
        return () -> future.cancel(false);
    }

    /**
     * Stops every scheduled tick and the scheduler thread.
     */
    @Override
    public void close() {
        executor.shutdownNow();
    }

    boolean isClosed() {
        return executor.isShutdown();
    }
}
