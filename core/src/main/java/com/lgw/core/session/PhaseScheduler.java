package com.lgw.core.session;

import java.time.Duration;

/**
 * Triggers the day/night switches of the games. Abstracted so that tests can fire the ticks by hand.
 */
public interface PhaseScheduler {

    /**
     * Calls {@code tick} every {@code period}, the first time one period from now.
     *
     * @return a handle to stop the ticks
     */
    Cancellable schedule(Runnable tick, Duration period);

    /** Stops a scheduled tick. Idempotent. */
    @FunctionalInterface
    interface Cancellable {
        void cancel();
    }
}
