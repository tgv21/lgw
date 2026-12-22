package com.lgw.backend.game;

import com.fasterxml.jackson.annotation.JsonInclude;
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
 * @param log                  what the narrator announced to everybody, oldest first (see {@link LogEntry})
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
        Instant createdAt,
        List<LogEntry> log) {

    /** Team whose members see each other while the game runs. */
    static final String WEREWOLF = "WEREWOLF";

    /** Death cause of a player who left the game for another lobby. */
    public static final String LEFT = "LEFT";

    public GameView {
        log = log == null ? List.of() : log;
    }

    /** A game without log entries. */
    public GameView(String id, GameStatus status, String map, Phase phase, int day, long phaseDurationSeconds,
                    Instant phaseEndsAt, List<PlayerView> players, List<VoteResultView> voteResults,
                    boolean compositionVisible, Map<String, Integer> rolesInPlay, String winningTeam,
                    List<String> winners, String interruptionReason, String createdBy, Instant createdAt) {
        this(id, status, map, phase, day, phaseDurationSeconds, phaseEndsAt, players, voteResults, compositionVisible,
                rolesInPlay, winningTeam, winners, interruptionReason, createdBy, createdAt, List.of());
    }

    /**
     * The game as a player sees it. While the game runs:
     * <ul>
     *   <li>roles and teams are secret: a player sees their own, and a werewolf (team) also sees the role and
     *       team of the other werewolves; the others are {@code null}, except for the dead players: a death
     *       announces the role;</li>
     *   <li>a living player only sees the players on the same place as them: the position of the others is
     *       {@code null}. A dead player, or someone outside the game (spectator), sees every position;</li>
     *   <li>who killed whom is secret, except for the killer;</li>
     *   <li>against whom a player voted today is secret, except for the voter (everybody sees who voted);</li>
     *   <li>the speed, moves left and end of the wait after the last move are secret, except for the player;</li>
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
                    boolean revealed = !player.alive();
                    PlayerView seen = revealed || (WEREWOLF.equals(viewerTeam) && WEREWOLF.equals(player.team()))
                            ? player : player.withRoleAndTeam(null, null);
                    if (seen.killedBy() != null && !seen.killedBy().equals(viewerId)) {
                        seen = seen.withKiller(null);
                    }
                    if (seen.votedFor() != null) {
                        seen = seen.withVote(null);
                    }
                    // A speed that grows at night would betray a werewolf.
                    seen = seen.withoutMovement();
                    boolean shown = seesEveryPlace || (viewerPlace != null && viewerPlace.equals(player.position()));
                    return shown ? seen : seen.withPosition(null);
                })
                .toList();
        return new GameView(id, status, map, phase, day, phaseDurationSeconds, phaseEndsAt, visible, voteResults,
                compositionVisible, compositionVisible ? rolesInPlay : null,
                winningTeam, winners, interruptionReason, createdBy, createdAt, log);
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
     * An announcement of the narrator, public: what every player of the game is told, whatever their role. The
     * fields that do not apply to its {@code type} are left out of the JSON.
     *
     * <ul>
     *   <li>{@link #GAME_STARTED}: the game starts ({@code phase}, {@code day});</li>
     *   <li>{@link #PHASE_CHANGED}: night falls or day breaks ({@code phase}, {@code day}: the new phase);</li>
     *   <li>{@link #PLAYER_DIED}: {@code playerId} died, {@code cause} {@code ADMIN}, {@code WEREWOLVES},
     *       {@code VOTE} or {@link #LEFT}, with their {@code role} and {@code team}, announced (never the
     *       killer);</li>
     *   <li>{@link #VOTE_RESULT}: the votes of {@code day} ({@code votes}: player id → count), {@code playerId} the
     *       eliminated player, {@code null} on a tie or without votes;</li>
     *   <li>{@link #GAME_ENDED}: {@code team} won, {@code players} the winners;</li>
     *   <li>{@link #GAME_INTERRUPTED}: the game stopped, {@code reason}.</li>
     * </ul>
     *
     * @param at    when the backend learnt it
     * @param phase phase of the game at that moment
     * @param day   day of the game at that moment
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LogEntry(Instant at, String type, Phase phase, int day, String playerId, String cause,
                           String role, String team, Map<String, Integer> votes, List<String> players,
                           String reason) {

        public static final String GAME_STARTED = "GAME_STARTED";
        public static final String PHASE_CHANGED = "PHASE_CHANGED";
        public static final String PLAYER_DIED = "PLAYER_DIED";
        public static final String VOTE_RESULT = "VOTE_RESULT";
        public static final String GAME_ENDED = "GAME_ENDED";
        public static final String GAME_INTERRUPTED = "GAME_INTERRUPTED";

        static LogEntry of(Instant at, String type, Phase phase, int day) {
            return new LogEntry(at, type, phase, day, null, null, null, null, null, null, null);
        }

        static LogEntry death(Instant at, Phase phase, int day, String playerId, String cause, String role,
                              String team) {
            return new LogEntry(at, PLAYER_DIED, phase, day, playerId, cause, role, team, null, null, null);
        }

        static LogEntry vote(Instant at, Phase phase, int day, Map<String, Integer> votes, String eliminatedId) {
            return new LogEntry(at, VOTE_RESULT, phase, day, eliminatedId, null, null, null, votes, null, null);
        }

        static LogEntry end(Instant at, Phase phase, int day, String winningTeam, List<String> winners) {
            return new LogEntry(at, GAME_ENDED, phase, day, null, null, null, winningTeam, null, winners, null);
        }

        static LogEntry interruption(Instant at, Phase phase, int day, String reason) {
            return new LogEntry(at, GAME_INTERRUPTED, phase, day, null, null, null, null, null, null, reason);
        }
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
     * @param speed      how many times the player may move during the current phase (the default speed of their
     *                   role, +1 at night for a role with {@code NIGHT_SPEED}); {@code null} if unknown or hidden from
     *                   the viewer (only the player sees it while the game runs: it would betray a werewolf at night)
     * @param movesLeft  how many moves the player has left this phase ({@code speed} minus the moves accepted since
     *                   the phase started); {@code null} like {@code speed}
     * @param nextMoveAt when the 20 s wait after the last move ends (approximate: the time the backend learnt the move,
     *                   plus 20 s; it may be past); {@code null} if the player never moved, or hidden from the viewer
     */
    public record PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                             String position, String killedBy, String deathCause, boolean voted, String votedFor,
                             Integer speed, Integer movesLeft, Instant nextMoveAt) {

        /** A player without death cause nor vote. */
        public PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                          String position, String killedBy) {
            this(id, name, avatarUrl, role, team, alive, position, killedBy, null, false, null);
        }

        /** A player whose speed is unknown and who never moved. */
        public PlayerView(String id, String name, String avatarUrl, String role, String team, boolean alive,
                          String position, String killedBy, String deathCause, boolean voted, String votedFor) {
            this(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted, votedFor, null, null,
                    null);
        }

        PlayerView withRoleAndTeam(String role, String team) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, speed, movesLeft, nextMoveAt);
        }

        PlayerView withPosition(String position) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, speed, movesLeft, nextMoveAt);
        }

        PlayerView withKiller(String killedBy) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, speed, movesLeft, nextMoveAt);
        }

        PlayerView withVote(String votedFor) {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, speed, movesLeft, nextMoveAt);
        }

        PlayerView withoutMovement() {
            return new PlayerView(id, name, avatarUrl, role, team, alive, position, killedBy, deathCause, voted,
                    votedFor, null, null, null);
        }
    }
}
