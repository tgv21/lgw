package com.lgw.backend.core.protocol;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A message the core sends to the backend. Mirrors {@code OutgoingMessage} of the core
 * (see {@code core/README.md}, "Core → backend").
 *
 * <p>Messages of a given game always arrive in order ({@code GAME_CREATED} first, {@code GAME_ENDED} last);
 * messages of different games may interleave. Map answers come right away, in the order of the queries.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = CoreEvent.GameCreated.class, name = "GAME_CREATED"),
        @JsonSubTypes.Type(value = CoreEvent.GameRejected.class, name = "GAME_REJECTED"),
        @JsonSubTypes.Type(value = CoreEvent.PlayerKilled.class, name = "PLAYER_KILLED"),
        @JsonSubTypes.Type(value = CoreEvent.PlayerMoved.class, name = "PLAYER_MOVED"),
        @JsonSubTypes.Type(value = CoreEvent.PhaseChanged.class, name = "PHASE_CHANGED"),
        @JsonSubTypes.Type(value = CoreEvent.VoteCast.class, name = "VOTE_CAST"),
        @JsonSubTypes.Type(value = CoreEvent.VoteResult.class, name = "VOTE_RESULT"),
        @JsonSubTypes.Type(value = CoreEvent.EventRejected.class, name = "EVENT_REJECTED"),
        @JsonSubTypes.Type(value = CoreEvent.GameEnded.class, name = "GAME_ENDED"),
        @JsonSubTypes.Type(value = CoreEvent.Error.class, name = "ERROR"),
        @JsonSubTypes.Type(value = CoreEvent.CoreShutdown.class, name = "CORE_SHUTDOWN"),
        @JsonSubTypes.Type(value = CoreEvent.MapList.class, name = "MAP_LIST"),
        @JsonSubTypes.Type(value = CoreEvent.MapDetails.class, name = "MAP_DETAILS"),
        @JsonSubTypes.Type(value = CoreEvent.MapNotFound.class, name = "MAP_NOT_FOUND"),
        @JsonSubTypes.Type(value = CoreEvent.RoleList.class, name = "ROLE_LIST")
})
public sealed interface CoreEvent {

    /** Protocol name of the {@code KILL_PLAYER} event, as found in {@link EventRejected#eventType()}. */
    String KILL_PLAYER = "KILL_PLAYER";
    /** Protocol name of the {@code MOVE_PLAYER} event, as found in {@link EventRejected#eventType()}. */
    String MOVE_PLAYER = "MOVE_PLAYER";
    /** Protocol name of the {@code USE_ABILITY} event, as found in {@link EventRejected#eventType()}. */
    String USE_ABILITY = "USE_ABILITY";

    /** {@link PlayerKilled#cause()} of an administration kill ({@code KILL_PLAYER}). */
    String CAUSE_ADMIN = "ADMIN";
    /** {@link PlayerKilled#cause()} of a werewolf's {@code NIGHT_KILL}. */
    String CAUSE_NIGHT_KILL = "NIGHT_KILL";
    /** {@link PlayerKilled#cause()} of the elimination by the vote at the end of a day. */
    String CAUSE_VOTE = "VOTE";

    /**
     * {@code GAME_CREATED}: the game is running.
     *
     * @param map                  name of the map set of the game
     * @param roles                role name of each player id
     * @param teams                team name of each player id (base team of their role)
     * @param positions            starting place of each player id
     * @param phase                phase at the start ({@code DAY})
     * @param day                  number of the day at the start (1)
     * @param phaseDurationSeconds duration of a day and of a night, in seconds
     */
    record GameCreated(String gameId, String map, Map<String, String> roles, Map<String, String> teams,
                       Map<String, String> positions, String phase, int day, long phaseDurationSeconds)
            implements CoreEvent {
    }

    /**
     * {@code GAME_REJECTED}: the configuration is illegal; no game was started.
     *
     * @param gameId the requested game id ({@code null} if it was missing)
     */
    record GameRejected(String gameId, String reason) implements CoreEvent {
    }

    /**
     * {@code PLAYER_KILLED}: a player died (administration kill, ability of another player, or vote); they leave
     * the map.
     *
     * @param killerId the player whose ability killed them, {@code null} for an administration kill or a vote
     * @param cause    why the player died: {@link #CAUSE_ADMIN}, {@link #CAUSE_NIGHT_KILL} or {@link #CAUSE_VOTE};
     *                 {@code null} from an older core (then: admin kill without killer, ability with one)
     */
    record PlayerKilled(String gameId, String playerId, String killerId, String cause) implements CoreEvent {

        /** Without cause, as an older core sends it. */
        public PlayerKilled(String gameId, String playerId, String killerId) {
            this(gameId, playerId, killerId, null);
        }

        /** Whether this death is the elimination by the vote of a day, which answers no event. */
        public boolean byVote() {
            return CAUSE_VOTE.equals(cause);
        }
    }

    /**
     * {@code VOTE_CAST}: the referee accepted a vote ({@code USE_ABILITY} with {@code VOTE}). It does not say
     * against whom: votes stay secret until {@link VoteResult} at the end of the day.
     *
     * @param playerId the player who voted
     */
    record VoteCast(String gameId, String playerId) implements CoreEvent {
    }

    /**
     * {@code VOTE_RESULT}: the day is over, its votes are revealed. Comes before the {@link PlayerKilled} of the
     * eliminated player (cause {@link #CAUSE_VOTE}) and the {@link PhaseChanged} to the night; sent every day, even
     * without votes.
     *
     * @param day          number of the day that ends
     * @param votes        number of votes against each player who got at least one (player id → count)
     * @param eliminatedId the only most voted player, {@code null} if nobody voted or on a tie
     */
    record VoteResult(String gameId, int day, Map<String, Integer> votes, String eliminatedId) implements CoreEvent {

        public VoteResult {
            // Keeps the order of the core (Map.copyOf would not).
            votes = votes == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(votes));
        }
    }

    /**
     * {@code PHASE_CHANGED}: day became night or night became day.
     *
     * @param phase {@code DAY} or {@code NIGHT}
     * @param day   number of the current day (the night belongs to the day before it)
     */
    record PhaseChanged(String gameId, String phase, int day) implements CoreEvent {
    }

    /** {@code PLAYER_MOVED}: the referee accepted a move from {@code from} to {@code to}. */
    record PlayerMoved(String gameId, String playerId, String from, String to) implements CoreEvent {
    }

    /**
     * {@code EVENT_REJECTED}: the referee refused an event; the game state is unchanged.
     *
     * @param eventType type of the refused event: {@link #KILL_PLAYER}, {@link #MOVE_PLAYER} or {@link #USE_ABILITY}
     */
    record EventRejected(String gameId, String eventType, String reason) implements CoreEvent {
    }

    /**
     * {@code GAME_ENDED}: only one team is left; the game is over and forgotten by the core.
     *
     * @param winners every player of the winning team, dead or alive
     */
    record GameEnded(String gameId, String winningTeam, List<String> winners) implements CoreEvent {
    }

    /** {@code ERROR}: the core could not understand a message, or refused the connection. */
    record Error(String reason) implements CoreEvent {
    }

    /**
     * {@code CORE_SHUTDOWN}: the core is stopping; last message before it closes the connection.
     *
     * @param interruptedGames games stopped without a winner
     */
    record CoreShutdown(String reason, List<String> interruptedGames) implements CoreEvent {
    }

    /** {@code MAP_LIST}: every map set of the core, sorted by name. */
    record MapList(List<MapSummary> maps) implements CoreEvent {

        /** @param playerCounts numbers of players the map supports, sorted */
        public record MapSummary(String name, String description, List<Integer> playerCounts) {
        }
    }

    /**
     * {@code MAP_DETAILS}: full description of a map set.
     *
     * @param nodes  places of the map
     * @param edges  undirected links between places, each one a pair of place names
     * @param spawns starting places per supported player count
     */
    record MapDetails(String name, String description, List<Node> nodes, List<List<String>> edges,
                      Map<Integer, List<String>> spawns) implements CoreEvent {

        /** @param capacity maximum number of players on the place at once */
        public record Node(String name, int capacity) {
        }
    }

    /** {@code MAP_NOT_FOUND}: answer to {@code GET_MAP} for an unknown map set. */
    record MapNotFound(String map, String reason) implements CoreEvent {
    }

    /** {@code ROLE_LIST}: every role the core knows, sorted by name. */
    record RoleList(List<RoleSummary> roles) implements CoreEvent {

        /**
         * @param name      name to use in the {@code roles} of {@code CREATE_GAME}
         * @param baseTeam  team of the player at the start of the game
         * @param abilities capabilities of the role
         */
        public record RoleSummary(String name, String baseTeam, List<AbilitySummary> abilities) {
        }

        /**
         * @param name        name to use in {@code USE_ABILITY}
         * @param description what the ability does
         * @param limit       how often the role may use it, e.g. {@code 1 per phase}
         */
        public record AbilitySummary(String name, String description, String limit) {
        }
    }
}
