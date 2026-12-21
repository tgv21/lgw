package com.lgw.core.session;

import com.lgw.core.domain.GameId;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.GameStart;
import com.lgw.core.game.MarksReport;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;

import java.util.List;

/**
 * Receives what happens in the games. Called from the thread of each game, so implementations
 * must be thread-safe. Notifications of a single game are always delivered in order.
 */
public interface GameListener {

    /** The game thread started: roles, teams and starting places are set. Always the first notification. */
    void onGameStarted(GameStart start);

    /** The referee applied the event, which caused these updates (in order). */
    void onEventAccepted(GameId gameId, GameEvent event, List<GameUpdate> updates);

    /** The referee refused the event. */
    void onEventRejected(GameId gameId, GameEvent event, String reason);

    /** The game changed on its own, without event (e.g. day became night). */
    void onGameUpdated(GameId gameId, List<GameUpdate> updates);

    /** Answer to {@link GameManager#requestMarks}: the marks after every event submitted before the request. */
    void onMarksReported(MarksReport report);

    /** Only one team is left: the game is over. Always the last notification of a finished game. */
    void onGameEnded(GameResult result);
}
