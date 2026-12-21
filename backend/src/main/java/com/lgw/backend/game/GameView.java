package com.lgw.backend.game;

import java.time.Instant;
import java.util.List;

/**
 * State of a game, as returned by the REST API.
 *
 * @param id                 game id
 * @param status             running, ended or interrupted
 * @param map                name of the map set (full map: {@code GET /api/games/{id}/map})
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
        String map,
        List<PlayerView> players,
        String winningTeam,
        List<String> winners,
        String interruptionReason,
        String createdBy,
        Instant createdAt) {

    /** Team whose members see each other while the game runs. */
    static final String WEREWOLF = "WEREWOLF";

    /**
     * The game as a player sees it. While the game runs:
     * <ul>
     *   <li>the teams are secret: a player sees their own team, and a werewolf also sees the other werewolves;
     *       the other teams are {@code null};</li>
     *   <li>a living player only sees the players on the same place as them: the position of the others is
     *       {@code null}. A dead player, or someone outside the game (spectator), sees every position.</li>
     * </ul>
     * Once the game is over, everything is shown.
     *
     * @param viewerId id of the player looking at the game; {@code null} shows everything (dev tools, tests)
     */
    public GameView visibleTo(String viewerId) {
        if (viewerId == null || status != GameStatus.RUNNING) {
            return this;
        }
        PlayerView viewer = players.stream()
                .filter(player -> player.id().equals(viewerId))
                .findFirst()
                .orElse(null);
        String viewerTeam = viewer == null ? null : viewer.team();
        // The dead and the spectators watch the whole map; a living player only sees their own place.
        boolean seesEveryPlace = viewer == null || !viewer.alive();
        String viewerPlace = seesEveryPlace ? null : viewer.position();
        List<PlayerView> visible = players.stream()
                .map(player -> {
                    if (player.id().equals(viewerId)) {
                        return player;
                    }
                    PlayerView seen = WEREWOLF.equals(viewerTeam) && WEREWOLF.equals(player.team())
                            ? player : player.withTeam(null);
                    boolean shown = seesEveryPlace || (viewerPlace != null && viewerPlace.equals(player.position()));
                    return shown ? seen : seen.withPosition(null);
                })
                .toList();
        return new GameView(id, status, map, visible, winningTeam, winners, interruptionReason, createdBy, createdAt);
    }

    /**
     * @param id        player id (Discord id)
     * @param name      name shown for the player (Discord display name, or the id)
     * @param avatarUrl Discord avatar of the player, or {@code null}
     * @param team      team given by the core; {@code null} when hidden from the viewer
     * @param alive     whether the player is still alive
     * @param position  place of the player on the map; {@code null} once dead (a dead player leaves the map),
     *                  or when hidden from the viewer (not on the same place)
     */
    public record PlayerView(String id, String name, String avatarUrl, String team, boolean alive, String position) {

        PlayerView withTeam(String team) {
            return new PlayerView(id, name, avatarUrl, team, alive, position);
        }

        PlayerView withPosition(String position) {
            return new PlayerView(id, name, avatarUrl, team, alive, position);
        }
    }
}
