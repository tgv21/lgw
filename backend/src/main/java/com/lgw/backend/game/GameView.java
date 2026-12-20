package com.lgw.backend.game;

import java.time.Instant;
import java.util.List;

/**
 * State of a game, as returned by the REST API.
 *
 * @param id                 game id
 * @param status             running, ended or interrupted
 * @param players            players in the order of the configuration
 * @param winningTeam        team that won, once {@link GameStatus#ENDED}
 * @param winners            players of the winning team (dead or alive), once {@link GameStatus#ENDED}
 * @param interruptionReason why the game was stopped, once {@link GameStatus#INTERRUPTED}
 * @param createdBy          Discord id of the player who created the game ({@code null} in dev mode)
 * @param createdAt          creation time
 */
public record GameView(
        String id,
        GameStatus status,
        List<PlayerView> players,
        String winningTeam,
        List<String> winners,
        String interruptionReason,
        String createdBy,
        Instant createdAt) {

    /**
     * @param id    player id
     * @param team  team given by the core
     * @param alive whether the player is still alive
     */
    public record PlayerView(String id, String team, boolean alive) {
    }
}
