package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;

import java.util.List;

/**
 * Outcome of a finished game.
 *
 * @param gameId      the game
 * @param winningTeam the last team standing
 * @param winners     every player of the winning team, dead or alive, in configuration order
 */
public record GameResult(GameId gameId, Team winningTeam, List<PlayerId> winners) {

    public GameResult {
        winners = List.copyOf(winners);
    }
}
