package com.lgw.core.session;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.event.GameEvent;

import java.util.Map;

/**
 * Receives what happens in the games. Called from the thread of each game, so implementations
 * must be thread-safe. Events of a single game are always notified in order.
 */
public interface GameListener {

    /** The game thread started and teams were given to the players. Always the first notification. */
    void onGameStarted(GameId gameId, Map<PlayerId, Team> assignments);

    /** The referee applied the event. */
    void onEventAccepted(GameId gameId, GameEvent event);

    /** The referee refused the event. */
    void onEventRejected(GameId gameId, GameEvent event, String reason);

    /** Only one team is left: the game is over. Always the last notification of a finished game. */
    void onGameEnded(GameResult result);
}
