package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;

import java.util.List;

/**
 * Outcome of a finished game.
 *
 * @param gameId      the game
 * @param winningTeam the last team standing ({@link Team#SOLO} when a solo player won alone,
 *                    {@link Team#COUPLE} when a couple won), {@code null} for a draw (nobody left alive)
 * @param winners     every player of the winning team, dead or alive, in configuration order; only the
 *                    winner for {@link Team#SOLO}; the members of the couple for {@link Team#COUPLE}
 *                    (lovers first); empty for a draw
 */
public record GameResult(GameId gameId, Team winningTeam, List<PlayerId> winners) {

    public GameResult {
        winners = List.copyOf(winners);
    }
}
