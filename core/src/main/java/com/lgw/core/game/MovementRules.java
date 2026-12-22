package com.lgw.core.game;

import java.time.Duration;

/**
 * Constants of the movement rules. Besides this cooldown, a player may only move as many times per
 * phase as their {@linkplain Player#speed() speed}.
 */
public final class MovementRules {

    /** Minimum delay between two moves of the same player, whatever their speed. */
    public static final Duration MOVE_COOLDOWN = Duration.ofSeconds(20);

    private MovementRules() {
    }
}
