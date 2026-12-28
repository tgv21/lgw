package com.lgw.core.role;

import com.lgw.core.domain.GameTime;

import java.util.List;
import java.util.Objects;

/**
 * At most a number of uses per window of time: subclasses only say which past uses fall in the same
 * window as the current moment.
 */
public abstract class CountingLimit implements UsageLimit {

    private final int maxUses;

    /**
     * @throws IllegalArgumentException if {@code maxUses} is not strictly positive
     */
    protected CountingLimit(int maxUses) {
        if (maxUses < 1) {
            throw new IllegalArgumentException("maxUses must be strictly positive: " + maxUses);
        }
        this.maxUses = maxUses;
    }

    public int maxUses() {
        return maxUses;
    }

    /**
     * @return whether a past use counts against the limit at {@code now}
     */
    protected abstract boolean sameWindow(GameTime use, GameTime now);

    /**
     * @return the window in words, after "per" (e.g. {@code phase})
     */
    protected abstract String windowName();

    @Override
    public final int remainingUses(List<GameTime> pastUses, GameTime now) {
        Objects.requireNonNull(now, "now");
        long used = pastUses.stream().filter(use -> sameWindow(use, now)).count();
        return (int) Math.max(0, maxUses - used);
    }

    @Override
    public final String description() {
        return maxUses + " per " + windowName();
    }

    @Override
    public final boolean equals(Object other) {
        return other != null && other.getClass() == getClass() && ((CountingLimit) other).maxUses == maxUses;
    }

    @Override
    public final int hashCode() {
        return Objects.hash(getClass(), maxUses);
    }

    @Override
    public final String toString() {
        return "UsageLimit[" + description() + "]";
    }
}
