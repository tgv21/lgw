package com.lgw.core.testsupport;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;

/**
 * Thread-safe time source that only moves when told to.
 */
public final class MutableClock implements InstantSource {

    private volatile Instant now;

    public MutableClock() {
        this(Instant.parse("2026-01-01T00:00:00Z"));
    }

    public MutableClock(Instant start) {
        this.now = start;
    }

    @Override
    public Instant instant() {
        return now;
    }

    public synchronized void advance(Duration duration) {
        now = now.plus(duration);
    }
}
