package com.lgw.core.domain;

/**
 * Part of the day/night cycle. A game starts during the day.
 */
public enum Phase {
    DAY,
    NIGHT;

    public Phase next() {
        return this == DAY ? NIGHT : DAY;
    }
}
