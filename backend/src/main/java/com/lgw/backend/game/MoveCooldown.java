package com.lgw.backend.game;

import com.lgw.backend.game.GameExceptions.InvalidSettingException;

/**
 * Minimum time between two moves of a player, whatever their speed and across phase changes: a setting of each game,
 * from {@value #MIN_SECONDS} second to the duration of a phase. The core enforces it, the backend refuses the values
 * out of bounds before asking the core and shows when the next move is possible.
 */
public final class MoveCooldown {

    /** Shortest one the core accepts, in seconds ({@code ConfigurationValidator.MIN_MOVE_COOLDOWN_SECONDS}). */
    public static final int MIN_SECONDS = 1;

    /** The one of a core or a configuration that does not say it, in seconds. */
    public static final int DEFAULT_SECONDS = 20;

    /** Name of the setting in the requests. */
    static final String FIELD = "moveCooldownSeconds";

    private MoveCooldown() {
    }

    /**
     * @param chosen               the one asked for, or {@code null} for the default one
     * @param defaultSeconds       the default one, brought within the bounds if needed
     * @param phaseDurationSeconds duration of a day and of a night in the game: the longest cooldown
     * @return the cooldown of the game, in seconds
     * @throws InvalidSettingException if the chosen one is out of bounds
     */
    public static int resolve(Integer chosen, int defaultSeconds, int phaseDurationSeconds) {
        if (chosen == null) {
            return Math.max(MIN_SECONDS, Math.min(defaultSeconds, phaseDurationSeconds));
        }
        if (chosen < MIN_SECONDS) {
            throw new InvalidSettingException(FIELD, "must be at least 1 second");
        }
        if (chosen > phaseDurationSeconds) {
            throw new InvalidSettingException(FIELD,
                    "must be at most " + phaseDurationSeconds + " seconds (the duration of a phase)");
        }
        return chosen;
    }
}
