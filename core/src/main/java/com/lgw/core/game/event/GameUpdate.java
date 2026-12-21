package com.lgw.core.game.event;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;

/**
 * A change of the game state, caused by an accepted event or by time (day/night cycle).
 */
public sealed interface GameUpdate {

    /**
     * The player died and left the map.
     *
     * @param player the dead player
     * @param killer the player whose ability killed them, {@code null} for an administration kill
     */
    record PlayerKilled(PlayerId player, PlayerId killer) implements GameUpdate {
    }

    /** The player went from one place to an adjacent one. */
    record PlayerMoved(PlayerId player, String from, String to) implements GameUpdate {
    }

    /**
     * Day became night or night became day.
     *
     * @param phase the new phase
     * @param day   number of the current day (1 for the first day and the night after it)
     */
    record PhaseChanged(Phase phase, int day) implements GameUpdate {
    }
}
