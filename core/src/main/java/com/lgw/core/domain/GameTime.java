package com.lgw.core.domain;

import java.util.Objects;

/**
 * A moment of the day/night cycle of a game: day 1 is the first day and the night after it.
 *
 * @param day   number of the day, from 1
 * @param phase part of that day
 */
public record GameTime(int day, Phase phase) {

    public GameTime {
        if (day < 1) {
            throw new IllegalArgumentException("day must be at least 1: " + day);
        }
        Objects.requireNonNull(phase, "phase");
    }
}
