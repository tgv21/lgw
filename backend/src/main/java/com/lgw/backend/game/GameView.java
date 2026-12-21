package com.lgw.backend.game;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * State of a game, as returned by the REST API.
 *
 * @param id                   game id
 * @param status               running, ended or interrupted
 * @param map                  name of the map set (full map: {@code GET /api/games/{id}/map})
 * @param phase                {@link Phase#DAY} or {@link Phase#NIGHT}; the game starts on day 1
 * @param day                  number of the current day (a night belongs to the day before it)
 * @param phaseDurationSeconds duration of a day and of a night
 * @param phaseEndsAt          when the core switches to the next phase (approximate: the time the backend
 *                             received the last phase change, plus the duration); {@code null} once over
 * @param players              players in the order of the configuration
 * @param voteResults          outcome of the vote of each day that ended, oldest first
 * @param compositionVisible   whether the players see the roles still in play while the game runs (a setting of
 *                             the lobby, applied by the backend only)
 * @param rolesInPlay          number of living players of each role, sorted by role name; {@code null} while the
 *                             game runs if the composition is hidden
 * @param winningTeam          team that won, once {@link GameStatus#ENDED}
 * @param winners              players of the winning team (dead or alive), once {@link GameStatus#ENDED}
 * @param interruptionReason   why the game was stopped, once {@link GameStatus#INTERRUPTED}
 * @param createdBy            Discord id of the player who created the game ({@code null} in dev mode)
 * @param createdAt            creation time
 */
public record GameView(
        String id,
        GameStatus status,
        String map,
        Phase phase,
        int day,
        long phaseDurationSeconds,
        Instant phaseEndsAt,
        List<PlayerView> players,
        List<VoteResultView> voteResults,
        boolean compositionVisible,
        Map<String, Integer> rolesInPlay,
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
     *   <li>roles and teams are secret: a player sees their own, and a werewolf (team) also sees the role and
     *       team of the other werewolves; the others are {@code null};</li>
     *   <li>a living player only sees the players on the same place as them: the position of the others is
     *       {@code null}. A dead player, or someone outside the game (spectator), sees every position;</li>
     *   <li>who killed whom is secret, except for the killer;</li>
     *   <li>against whom a player voted today is secret, except for the voter (everybody sees who voted);</li>
     *   <li>the roles still in play are hidden if the composition is not visible.</li>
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
                        return player.killedBy() == null || player.killedBy().equals(viewerId)
                                ? player : player.withKiller(null);
                    }
                    PlayerView seen = WEREWOLF.equals(viewerTeam) && WEREWOLF.equals(player.team())
                            ? player : player.withRoleAndTeam(null, null);
                    if (seen.killedBy() != null && !seen.killedBy().equals(viewerId)) {
                        seen = seen.withKiller(null);
                    }
                    if (seen.votedFor() != null) {
                        seen = seen.withVote(null);
                    }
                    boolean shown = seesEveryPlace || (viewerPlace != null && viewerPlace.equals(player.position()));
                    return shown ? seen : seen.withPosition(null);
                })
                .toList();
        return new GameView(id, status, map, phase, day, phaseDurationSeconds, phaseEndsAt, visible, voteResults,
                compositionVisible, compositionVisible ? rolesInPlay : null,
                winningTeam, winners, interruptionReason, createdBy, createdAt);
    }

    /**
     * Whether {@code viewerId} may see the marks of the werewolves ({@link GameMarks}) while the game runs: only
     * the players of the werewolf team, dead or alive. {@code null} (dev tools, tests) sees them.
     */
    public boolean showsMarksTo(String viewerId) {
        return viewerId == null || players.stream()
                .anyMatch(player -> player.id().equals(viewerId) && WEREWOLF.equals(player.team()));
    }

    /**
     * The vote of a day, revealed when the day ends.
     *
     * @param day          number of the day
     * @param votes        number of votes against each player who got at least one (player id → count)
     * @param eliminatedId the player eliminated by the village, {@code null} if nobody voted or on a tie
     */
    public record VoteResultView(int day, Map<String, Integer> votes, String eliminatedId) {
    }

    /**
     * @param id        player id (Discord id)
     * @param name      name shown for the player (Discord display name, or the id)
     * @param avatarUrl Discord avatar of the player, or {@code null}
     * @param role      role given by the core ({@code villager}, {@code werewolf}); {@code null} when hidden
     * @param team      current team ({@code VILLAGER}, {@code WEREWOLF}); {@code null} when hidden from the viewer
     * @param alive     whether the player is still alive
     * @param position  place of the player on the map; {@code null} once dead (a dead player leaves the map),
     *                  or when hidden from the viewer (not on the same place)
     * @param killedBy  the player whose ability killed them; {@code null} if alive, killed by an administrator,
     *                  by the werewolves or by the vote, or hidden from the viewer
     * @param deathCause why the player died ({@code ADMIN}, {@code WEREWOLVES}, {@code VOTE}); {@code null} while
     *                  alive, or if the core did not say
     * @param voted     whether the player voted during the current day
     * @param votedFor  against whom the player voted during the current day; {@code null} if they did not vote, or
     *                  hidden from the viewer (only the voter sees it while the game runs)
     */
    public record PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                             String position, String killedBy, String deathCause, boolean voted, String votedFor) {

        /** A player without death cause nor vote. */
        public PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                          String position, String killedBy) {
            this(id, name, avatarUrl, role, team, alive, position, killedBy, null, false, null);
        }

        PlayerView withRoleAndTeam(String role, String team) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor);
        }

        PlayerView withPosition(String position) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor);
        }

        PlayerView withKiller(String killedBy) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor);
        }

        PlayerView withVote(String votedFor) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor);
        }
    }
}
