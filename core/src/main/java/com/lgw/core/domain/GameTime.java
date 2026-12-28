package com.lgw.core.domain;

import java.util.Objects;

/**
 * A moment of the day/night cycle of a game: day 1 is the first day and the night after it.
 *
 * @param day   number of the day, from 1
 * @param phase part of that day
 */
public record GameTime(int day, Phase phase) implements Comparable<GameTime> {

    public GameTime {
        if (day < 1) {
            throw new IllegalArgumentException("day must be at least 1: " + day);
        }
        Objects.requireNonNull(phase, "phase");
    }

    /**
     * @return the phase right after this one (the night of the same day, or the next day)
     */
    public GameTime next() {
        return phase == Phase.DAY ? new GameTime(day, Phase.NIGHT) : new GameTime(day + 1, Phase.DAY);
    }

    /** Chronological order: day 1, night 1, day 2... */
    @Override
    public int compareTo(GameTime other) {
        int byDay = Integer.compare(day, other.day);
        return byDay != 0 ? byDay : phase.compareTo(other.phase);
    }
}
