package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;

/**
 * A change of the game state caused by an accepted event. One event may cause several updates.
 */
public sealed interface GameUpdate {

    /** The player died and left the map. */
    record PlayerKilled(PlayerId player) implements GameUpdate {
    }

    /** The player went from one place to an adjacent one. */
    record PlayerMoved(PlayerId player, String from, String to) implements GameUpdate {
    }
}
