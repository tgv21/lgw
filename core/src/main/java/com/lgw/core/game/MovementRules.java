package com.lgw.core.game;

import java.time.Duration;

/**
 * Constants of the movement rules.
 */
public final class MovementRules {

    /** Minimum delay between two moves of the same player (arbitrary for now). */
    public static final Duration MOVE_COOLDOWN = Duration.ofSeconds(5);

    private MovementRules() {
    }
}
