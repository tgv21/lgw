package com.lgw.backend.game;

/** Moment of a running game: the core switches between them every phase duration, starting with the day. */
public enum Phase {
    DAY,
    /** Werewolves may use {@code MARK}; the most marked player dies when the night ends. */
    NIGHT;

    /** The phase named by the core, {@code null} if unknown. */
    static Phase of(String name) {
        if (name == null) {
            return null;
        }
        try {
            return valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
