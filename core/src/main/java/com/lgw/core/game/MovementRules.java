package com.lgw.core.game;

import java.time.Duration;

/**
 * Constants of the movement rules. Each game chooses its cooldown, the minimum delay between two moves of the
 * same player, whatever their speed ({@link GameSetup#moveCooldown()}): at most the
 * duration of a phase. Besides this cooldown, a player may only move as many times per phase as their {@linkplain Player#speed() speed}.
 */
public final class MovementRules {

    /** Cooldown of the games created without one. */
    public static final Duration DEFAULT_MOVE_COOLDOWN = Duration.ofSeconds(20);

    private MovementRules() {
    }

    /**
     * @return the cooldown of a game that does not choose one: {@link #DEFAULT_MOVE_COOLDOWN}, or the phase
     *         duration if it is shorter
     */
    public static Duration defaultCooldown(Duration phaseDuration) {
        return phaseDuration.compareTo(DEFAULT_MOVE_COOLDOWN) < 0 ? phaseDuration : DEFAULT_MOVE_COOLDOWN;
    }
}
