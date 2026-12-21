package com.lgw.core.testsupport;

import com.lgw.core.session.PhaseScheduler;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * {@link PhaseScheduler} whose ticks only fire when the test calls {@link #fire()}. Thread-safe.
 */
public final class ManualPhaseScheduler implements PhaseScheduler {

    private final class Entry implements Cancellable {
        private final Runnable tick;
        private final Duration period;
        private volatile boolean cancelled;

        private Entry(Runnable tick, Duration period) {
            this.tick = tick;
            this.period = period;
        }

        @Override
        public void cancel() {
            cancelled = true;
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    @Override
    public synchronized Cancellable schedule(Runnable tick, Duration period) {
        Entry entry = new Entry(tick, period);
        entries.add(entry);
        notifyAll();
        return entry;
    }

    /**
     * Fires one tick of every active schedule.
     */
    public void fire() {
        List<Entry> active;
        synchronized (this) {
            active = entries.stream().filter(entry -> !entry.cancelled).toList();
        }
        active.forEach(entry -> entry.tick.run());
    }

    /**
     * @return number of schedules not cancelled
     */
    public synchronized int activeCount() {
        return (int) entries.stream().filter(entry -> !entry.cancelled).count();
    }

    /**
     * @return the periods of every schedule ever registered, in order
     */
    public synchronized List<Duration> periods() {
        return entries.stream().map(entry -> entry.period).toList();
    }

    /**
     * Waits until at least {@code count} schedules were registered (game threads register on start).
     */
    public synchronized void awaitScheduled(int count) {
        long deadline = System.nanoTime() + Await.DEFAULT_TIMEOUT.toNanos();
        while (entries.size() < count) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                throw new AssertionError("timed out waiting for " + count + " schedules, got " + entries.size());
            }
            try {
                wait(Math.max(1, remaining / 1_000_000));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("interrupted", e);
            }
        }
    }

    List<Entry> entries() {
        return new ArrayList<>(entries);
    }
}
