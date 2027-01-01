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
        @JsonSubTypes.Type(value = CoreEvent.PlayerMarked.class, name = "PLAYER_MARKED"),
        @JsonSubTypes.Type(value = CoreEvent.Marks.class, name = "MARKS"),
        @JsonSubTypes.Type(value = CoreEvent.QueryRejected.class, name = "QUERY_REJECTED"),
        @JsonSubTypes.Type(value = CoreEvent.PlayerMoved.class, name = "PLAYER_MOVED"),
        @JsonSubTypes.Type(value = CoreEvent.PhaseChanged.class, name = "PHASE_CHANGED"),
        @JsonSubTypes.Type(value = CoreEvent.VoteCast.class, name = "VOTE_CAST"),
        @JsonSubTypes.Type(value = CoreEvent.VoteResult.class, name = "VOTE_RESULT"),
        @JsonSubTypes.Type(value = CoreEvent.RoleSeen.class, name = "ROLE_SEEN"),
        @JsonSubTypes.Type(value = CoreEvent.RoleAnnounced.class, name = "ROLE_ANNOUNCED"),
        @JsonSubTypes.Type(value = CoreEvent.PlayerProtected.class, name = "PLAYER_PROTECTED"),
        @JsonSubTypes.Type(value = CoreEvent.PlayerTeleported.class, name = "PLAYER_TELEPORTED"),
        @JsonSubTypes.Type(value = CoreEvent.PlaceScattered.class, name = "PLACE_SCATTERED"),
        @JsonSubTypes.Type(value = CoreEvent.PlacesEnlarged.class, name = "PLACES_ENLARGED"),
        @JsonSubTypes.Type(value = CoreEvent.IdiotRevealed.class, name = "IDIOT_REVEALED"),
        @JsonSubTypes.Type(value = CoreEvent.LonersSpotted.class, name = "LONERS_SPOTTED"),
        @JsonSubTypes.Type(value = CoreEvent.PlayersCounted.class, name = "PLAYERS_COUNTED"),
        @JsonSubTypes.Type(value = CoreEvent.CorpseAppeared.class, name = "CORPSE_APPEARED"),
        @JsonSubTypes.Type(value = CoreEvent.CorpseRemoved.class, name = "CORPSE_REMOVED"),
        @JsonSubTypes.Type(value = CoreEvent.PlayerRevived.class, name = "PLAYER_REVIVED"),
        @JsonSubTypes.Type(value = CoreEvent.EventRejected.class, name = "EVENT_REJECTED"),
        @JsonSubTypes.Type(value = CoreEvent.GameEnded.class, name = "GAME_ENDED"),
        @JsonSubTypes.Type(value = CoreEvent.Error.class, name = "ERROR"),
        @JsonSubTypes.Type(value = CoreEvent.CoreShutdown.class, name = "CORE_SHUTDOWN"),
        @JsonSubTypes.Type(value = CoreEvent.GameList.class, name = "GAME_LIST"),
        @JsonSubTypes.Type(value = CoreEvent.MapList.class, name = "MAP_LIST"),
        @JsonSubTypes.Type(value = CoreEvent.MapDetails.class, name = "MAP_DETAILS"),
        @JsonSubTypes.Type(value = CoreEvent.MapNotFound.class, name = "MAP_NOT_FOUND"),
        @JsonSubTypes.Type(value = CoreEvent.RoleList.class, name = "ROLE_LIST"),
        @JsonSubTypes.Type(value = CoreEvent.DeathAbilityAvailable.class, name = "DEATH_ABILITY_AVAILABLE"),
        @JsonSubTypes.Type(value = CoreEvent.MarksCounted.class, name = "MARKS_COUNTED"),
        @JsonSubTypes.Type(value = CoreEvent.BearGrowled.class, name = "BEAR_GROWLED"),
        @JsonSubTypes.Type(value = CoreEvent.CoupleFormed.class, name = "COUPLE_FORMED"),
        @JsonSubTypes.Type(value = CoreEvent.CoupleJoined.class, name = "COUPLE_JOINED"),
        @JsonSubTypes.Type(value = CoreEvent.CoupleLeft.class, name = "COUPLE_LEFT"),
        @JsonSubTypes.Type(value = CoreEvent.CoupleMessage.class, name = "COUPLE_MESSAGE"),
        @JsonSubTypes.Type(value = CoreEvent.RoleGuessed.class, name = "ROLE_GUESSED"),
        @JsonSubTypes.Type(value = CoreEvent.PreyChosen.class, name = "PREY_CHOSEN"),
        @JsonSubTypes.Type(value = CoreEvent.InfectionArmed.class, name = "INFECTION_ARMED"),
        @JsonSubTypes.Type(value = CoreEvent.PlayerInfected.class, name = "PLAYER_INFECTED"),
        @JsonSubTypes.Type(value = CoreEvent.InfectionAnnounced.class, name = "INFECTION_ANNOUNCED"),
        @JsonSubTypes.Type(value = CoreEvent.PhaseSkipVoted.class, name = "PHASE_SKIP_VOTED"),
        @JsonSubTypes.Type(value = CoreEvent.MayorElected.class, name = "MAYOR_ELECTED"),
        @JsonSubTypes.Type(value = CoreEvent.TieBreakStarted.class, name = "TIE_BREAK_STARTED"),
        @JsonSubTypes.Type(value = CoreEvent.SuccessionOpened.class, name = "SUCCESSION_OPENED"),
        @JsonSubTypes.Type(value = CoreEvent.MayorNamed.class, name = "MAYOR_NAMED")
})
public sealed interface CoreEvent {

    /** Protocol name of the {@code KILL_PLAYER} event, as found in {@link EventRejected#eventType()}. */
    String KILL_PLAYER = "KILL_PLAYER";
    /** Protocol name of the {@code MOVE_PLAYER} event, as found in {@link EventRejected#eventType()}. */
    String MOVE_PLAYER = "MOVE_PLAYER";
    /** Protocol name of the {@code USE_ABILITY} event, as found in {@link EventRejected#eventType()}. */
    String USE_ABILITY = "USE_ABILITY";
    /** Protocol name of the {@code SEND_COUPLE_MESSAGE} event, as found in {@link EventRejected#eventType()}. */
    String SEND_COUPLE_MESSAGE = "SEND_COUPLE_MESSAGE";
    /** Protocol name of the {@code SKIP_PHASE} event, as found in {@link EventRejected#eventType()}. */
    String SKIP_PHASE = "SKIP_PHASE";
    /** Protocol name of the {@code BREAK_TIE} event, as found in {@link EventRejected#eventType()}. */
    String BREAK_TIE = "BREAK_TIE";
    /** Protocol name of the {@code NAME_SUCCESSOR} event, as found in {@link EventRejected#eventType()}. */
    String NAME_SUCCESSOR = "NAME_SUCCESSOR";
    /** Protocol name of the {@code GET_MARKS} query, as found in {@link QueryRejected#query()}. */
    String GET_MARKS = "GET_MARKS";

    /** {@link PlayerKilled#cause()} of an administration kill ({@code KILL_PLAYER}). */
    String CAUSE_ADMIN = "ADMIN";
    /** {@link PlayerKilled#cause()} of the kill of the werewolves, at the end of a night. */
    String CAUSE_WEREWOLVES = "WEREWOLVES";
    /** {@link PlayerKilled#cause()} of the elimination by the vote at the end of a day. */
    String CAUSE_VOTE = "VOTE";
    /** {@link PlayerKilled#cause()} of a kill by the assassin ({@code ASSASSINATE}): {@code killerId} is the assassin. */
    String CAUSE_ASSASSIN = "ASSASSIN";
    /** {@link PlayerKilled#cause()} of the other lover of a lover who died: they die of grief, at once. */
    String CAUSE_LOVE = "LOVE";
    /** {@link PlayerKilled#cause()} of the shot of a dead hunter ({@code SHOOT}): {@code killerId} is the hunter. */
    String CAUSE_HUNTER = "HUNTER";
    /** {@link PlayerKilled#cause()} of a right guess of Kira ({@code GUESS}), at dawn: {@code killerId} is Kira. */
    String CAUSE_KIRA = "KIRA";
    /** {@link PlayerKilled#cause()} of the prey of the white werewolf ({@code DEVOUR}), at dawn: {@code killerId} is them. */
    String CAUSE_WHITE_WEREWOLF = "WHITE_WEREWOLF";

    /**
     * {@code GAME_CREATED}: the game is running.
     *
     * @param map                  name of the map set of the game
     * @param roles                role name of each player id
     * @param teams                team name of each player id (base team of their role)
     * @param speeds               speed of each player id (default speed of their role): moves allowed per phase;
     *                             empty from an older core
     * @param positions            starting place of each player id
     * @param phase                phase at the start ({@code DAY})
     * @param day                  number of the day at the start (1)
     * @param phaseDurationSeconds duration of a day and of a night, in seconds
     * @param moveCooldownSeconds  minimum time between two moves of a player, in seconds; 20 from an older core, which
     *                             does not say it
     */
    record GameCreated(String gameId, String map, Map<String, String> roles, Map<String, String> teams,
                       Map<String, Integer> speeds, Map<String, String> positions, String phase, int day,
                       long phaseDurationSeconds, Long moveCooldownSeconds) implements CoreEvent {

        /** The constant of the cores that do not say it, in seconds. */
        private static final long OLDER_CORE_MOVE_COOLDOWN = 20;

        public GameCreated {
            speeds = speeds == null ? Map.of() : speeds;
            moveCooldownSeconds = moveCooldownSeconds == null ? OLDER_CORE_MOVE_COOLDOWN : moveCooldownSeconds;
        }

        /** Without move cooldown, as an older core sends it. */
        public GameCreated(String gameId, String map, Map<String, String> roles, Map<String, String> teams,
                           Map<String, Integer> speeds, Map<String, String> positions, String phase, int day,
                           long phaseDurationSeconds) {
            this(gameId, map, roles, teams, speeds, positions, phase, day, phaseDurationSeconds, null);
        }

        /** Without speeds, as an older core sends it. */
        public GameCreated(String gameId, String map, Map<String, String> roles, Map<String, String> teams,
                           Map<String, String> positions, String phase, int day, long phaseDurationSeconds) {
            this(gameId, map, roles, teams, Map.of(), positions, phase, day, phaseDurationSeconds);
        }
    }

    /**
     * {@code GAME_REJECTED}: the configuration is illegal; no game was started.
     *
     * @param gameId the requested game id ({@code null} if it was missing)
     */
    record GameRejected(String gameId, String reason) implements CoreEvent {
    }

    /**
     * {@code PLAYER_KILLED}: a player died (administration kill, kill of the werewolves at the end of a night, or
     * vote at the end of a day); they leave the map.
     *
     * @param killerId the player whose ability killed them: the assassin for {@link #CAUSE_ASSASSIN}, otherwise
     *                 {@code null}
     * @param cause    why the player died: {@link #CAUSE_ADMIN}, {@link #CAUSE_WEREWOLVES}, {@link #CAUSE_VOTE} or
     *                 {@link #CAUSE_ASSASSIN};
     *                 {@code null} from an older core (then: admin kill without killer, ability with one)
     * @param infected whether the dead player had been infected (even if revived since); {@code false} from an older
     *                 core
     */
    record PlayerKilled(String gameId, String playerId, String killerId, String cause, Boolean infected)
            implements CoreEvent {

        public PlayerKilled {
            infected = Boolean.TRUE.equals(infected);
        }

        /** The death of a player who was never infected. */
        public PlayerKilled(String gameId, String playerId, String killerId, String cause) {
            this(gameId, playerId, killerId, cause, false);
        }

        /** Without cause, as an older core sends it. */
        public PlayerKilled(String gameId, String playerId, String killerId) {
            this(gameId, playerId, killerId, null, false);
        }

        /** Whether this death is the elimination by the vote of a day, which answers no event. */
        public boolean byVote() {
            return CAUSE_VOTE.equals(cause);
        }

        /** Whether this death is the kill of the assassin, which answers their {@code ASSASSINATE}. */
        public boolean byAssassin() {
            return CAUSE_ASSASSIN.equals(cause);
        }

        /** Whether this death is the shot of a dead hunter, which answers their {@code SHOOT}. */
        public boolean byHunter() {
            return CAUSE_HUNTER.equals(cause);
        }

        /** Whether this death is the kill of the werewolves at the end of a night, which answers no event. */
        public boolean byWerewolves() {
            return CAUSE_WEREWOLVES.equals(cause);
        }
    }

    /**
     * {@code PLAYER_MARKED}: the referee accepted a mark ({@code USE_ABILITY} with {@code MARK}). Nobody dies
     * right away: when the night ends, the player marked by the most werewolves dies ({@link PlayerKilled} with
     * cause {@link #CAUSE_WEREWOLVES}).
     *
     * @param playerId the werewolf who marked
     * @param target   the marked player
     */
    record PlayerMarked(String gameId, String playerId, String target) implements CoreEvent {
    }

    /**
     * {@code MARKS}: answer to {@code GET_MARKS}, the marks of the current night.
     *
     * @param phase {@code DAY} (no marks) or {@code NIGHT}
     * @param day   number of the current day
     * @param marks the werewolves who marked each player (player id → werewolf ids), only marked players
     */
    record Marks(String gameId, String phase, int day, Map<String, List<String>> marks) implements CoreEvent {

        public Marks {
            // Keeps the order of the core (Map.copyOf would not).
            Map<String, List<String>> copy = new LinkedHashMap<>();
            if (marks != null) {
                marks.forEach((target, markers) ->
                        copy.put(target, markers == null ? List.of() : List.copyOf(markers)));
            }
            marks = Collections.unmodifiableMap(copy);
        }
    }

    /**
     * {@code QUERY_REJECTED}: a query about a game could not be answered (unknown or finished game).
     *
     * @param query type of the query, e.g. {@link #GET_MARKS}
     */
    record QueryRejected(String gameId, String query, String reason) implements CoreEvent {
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
     * {@code PHASE_SKIP_VOTED}: a player voted to skip the phase, or withdrew their vote ({@code SKIP_PHASE}). When
     * it was the last vote missing, the end of the phase follows ({@link PhaseChanged}...).
     *
     * @param playerId the voter: anonymous, never told to the other players
     * @param skip     whether they now want to skip the phase
     */
    record PhaseSkipVoted(String gameId, String playerId, boolean skip) implements CoreEvent {
    }

    /**
     * {@code VOTE_RESULT}: the day is over, its votes are revealed. Comes before the {@link PlayerKilled} of the
     * eliminated player (cause {@link #CAUSE_VOTE}) and the {@link PhaseChanged} to the night; sent every day from
     * day 2, even without votes (day 1 ends with {@link MayorElected} instead). On a tie, it waits for the mayor
     * ({@link TieBreakStarted}).
     *
     * @param day          number of the day that ends
     * @param votes        number of votes against each player who got at least one (player id → count)
     * @param eliminatedId the most voted player, or the one the mayor chose on a tie; {@code null} if nobody voted, or
     *                     on a tie nobody broke
     */
    record VoteResult(String gameId, int day, Map<String, Integer> votes, String eliminatedId) implements CoreEvent {

        public VoteResult {
            // Keeps the order of the core (Map.copyOf would not).
            votes = votes == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(votes));
        }
    }

    /**
     * {@code MAYOR_ELECTED}: day 1 is over, and so is the election of the mayor. Before the {@link PhaseChanged}. Public.
     *
     * @param votes    number of votes for each player who got at least one
     * @param playerId the mayor, {@code null} if nobody voted
     */
    record MayorElected(String gameId, Map<String, Integer> votes, String playerId) implements CoreEvent {

        public MayorElected {
            votes = votes == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(votes));
        }
    }

    /**
     * {@code TIE_BREAK_STARTED}: the vote of the day is tied; the day goes on until the mayor chooses who is eliminated
     * ({@code BREAK_TIE}), or for {@code durationSeconds}. The {@link VoteResult} follows. Public.
     *
     * @param playerId the mayor
     * @param tied     the most voted players
     */
    record TieBreakStarted(String gameId, String playerId, List<String> tied, long durationSeconds)
            implements CoreEvent {

        public TieBreakStarted {
            tied = tied == null ? List.of() : List.copyOf(tied);
        }
    }

    /**
     * {@code SUCCESSION_OPENED}: the mayor is dead and their corpse is gone: they may name their successor
     * ({@code NAME_SUCCESSOR}) within {@code durationSeconds}. Private to them.
     */
    record SuccessionOpened(String gameId, String playerId, long durationSeconds) implements CoreEvent {
    }

    /**
     * {@code MAYOR_NAMED}: the dead mayor {@code previousId} made {@code playerId} the new mayor, or did not
     * in time and they were drawn at {@code random}. Public.
     */
    record MayorNamed(String gameId, String previousId, String playerId, boolean random) implements CoreEvent {
    }

    /**
     * {@code ROLE_SEEN}: the referee accepted a {@code SEE} (seer, chatty seer). Private to the seer.
     *
     * @param playerId the seer
     * @param target   the seen player
     * @param role     role name of the seen player
     */
    record RoleSeen(String gameId, String playerId, String target, String role) implements CoreEvent {
    }

    /**
     * {@code ROLE_ANNOUNCED}: a chatty seer saw a role; it is announced to every player, without saying whose role
     * it is nor who saw it. Follows the {@link RoleSeen} of that seer.
     *
     * @param role the seen role name
     */
    record RoleAnnounced(String gameId, String role) implements CoreEvent {
    }

    /**
     * {@code PLAYER_PROTECTED}: the referee accepted a {@code PROTECT} (bodyguard): the target cannot be killed by
     * the werewolves at the end of the following night. Private to the bodyguard.
     *
     * @param playerId the bodyguard
     * @param target   the protected player (the bodyguard may protect themselves)
     */
    record PlayerProtected(String gameId, String playerId, String target) implements CoreEvent {
    }

    /**
     * {@code PLAYER_TELEPORTED}: the referee accepted a {@code TELEPORT} (trickster werewolf) on the place of the
     * target, who now stands on a random one. One per player who left the place, then {@link PlaceScattered}. Private to
     * the target, who is not told who did it.
     *
     * @param playerId the trickster werewolf
     * @param target   the teleported player
     * @param from     the place they left
     * @param to       the place they are now on
     */
    record PlayerTeleported(String gameId, String playerId, String target, String from, String to)
            implements CoreEvent {
    }

    /**
     * {@code PLACE_SCATTERED}: the referee accepted a {@code TELEPORT}, after the {@link PlayerTeleported} of everybody
     * who left the place (nobody, if it was empty). Private to the trickster werewolf.
     *
     * @param playerId the trickster werewolf
     * @param place    the place they chose
     */
    record PlaceScattered(String gameId, String playerId, String place) implements CoreEvent {
    }

    /**
     * {@code PLACES_ENLARGED}: every place of the map holds one more player from now on (every two days). Public.
     *
     * @param extraCapacity how many seats every place gained since the start of the game
     */
    record PlacesEnlarged(String gameId, int extraCapacity) implements CoreEvent {
    }

    /**
     * {@code IDIOT_REVEALED}: the vote designated the village idiot for the first time: they survive (no
     * {@link PlayerKilled}), are revealed and lose {@code VOTE}. Follows the {@link VoteResult}. Public.
     *
     * @param playerId the village idiot
     */
    record IdiotRevealed(String gameId, String playerId) implements CoreEvent {
    }

    /**
     * {@code LONERS_SPOTTED}: the referee accepted a {@code SPOT_LONERS} (Warwick, at night): the places where exactly
     * one living player stands at that moment. Private to that player.
     *
     * @param playerId the player who asked
     * @param places   the places, in map order
     */
    record LonersSpotted(String gameId, String playerId, List<String> places) implements CoreEvent {

        public LonersSpotted {
            places = places == null ? List.of() : List.copyOf(places);
        }
    }

    /**
     * {@code PLAYERS_COUNTED}: the referee accepted a {@code COUNT_PLAYERS} (little girl, at night): how many living
     * players stand on each place at that moment. Private to that player.
     *
     * @param playerId the player who asked
     * @param counts   number of living players on every place (0 included)
     */
    record PlayersCounted(String gameId, String playerId, Map<String, Integer> counts) implements CoreEvent {

        public PlayersCounted {
            counts = counts == null ? Map.of() : Map.copyOf(counts);
        }
    }

    /**
     * {@code CORPSE_APPEARED}: a dead player left a corpse where they died, for one day (not after a vote nor a kill
     * of the assassin). Right after the {@link PlayerKilled}. Public.
     *
     * @param playerId the dead player
     * @param place    where the corpse lies
     */
    record CorpseAppeared(String gameId, String playerId, String place) implements CoreEvent {
    }

    /**
     * {@code CORPSE_REMOVED}: a corpse disappeared, one day after the death (right after the {@link PhaseChanged}).
     * Public.
     *
     * @param playerId the dead player
     * @param place    where the corpse lay
     */
    record CorpseRemoved(String gameId, String playerId, String place) implements CoreEvent {
    }

    /**
     * {@code PLAYER_REVIVED}: the referee accepted a {@code RESURRECT} (witch): the dead player is alive again on the
     * place of their corpse, which is gone, with their role, team and speed.
     *
     * @param reviverId the witch
     * @param playerId  the player back to life
     * @param place     where they stand
     */
    record PlayerRevived(String gameId, String reviverId, String playerId, String place) implements CoreEvent {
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

    /**
     * {@code GAME_LIST}: the games the core is running, answer to {@code LIST_GAMES}.
     *
     * @param gameIds ids of the running games
     */
    record GameList(List<String> gameIds) implements CoreEvent {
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

    /**
     * {@code DEATH_ABILITY_AVAILABLE}: a player who just died may still use an ability (the hunter's {@code SHOOT}),
     * during the phase of their death and the next one. Private to that player.
     */
    record DeathAbilityAvailable(String gameId, String playerId, String ability) implements CoreEvent {
    }

    /**
     * {@code MARKS_COUNTED}: at the end of a night, how many living werewolves marked a living hunter
     * ({@code SENSE_MARKS}). Private to that player.
     */
    record MarksCounted(String gameId, String playerId, int marks) implements CoreEvent {
    }

    /**
     * {@code BEAR_GROWLED}: at daybreak from day 2, how many werewolves (white, in a couple and infected
     * included, even the tamer) stand on the place of the living bear tamer ({@code GROWL}). Public.
     *
     * @param playerId the bear tamer
     */
    record BearGrowled(String gameId, String playerId, String place, int werewolves) implements CoreEvent {
    }

    /**
     * {@code COUPLE_FORMED}: a cupid paired two lovers ({@code PAIR}), or they are the random couple of the game (right after
     * {@code GAME_CREATED}); sent once per lover, to that lover only.
     *
     * @param couple    number of the couple in the game, from 1
     * @param playerId  the lover told
     * @param partnerId the other lover
     */
    record CoupleFormed(String gameId, int couple, String playerId, String partnerId) implements CoreEvent {
    }

    /**
     * {@code COUPLE_JOINED}: a player who is not a lover (the cupid who formed it) joined a couple: they win with it
     * without dying with it. Private to that player.
     */
    record CoupleJoined(String gameId, int couple, String playerId, List<String> lovers) implements CoreEvent {

        public CoupleJoined {
            lovers = lovers == null ? List.of() : List.copyOf(lovers);
        }
    }

    /** {@code COUPLE_LEFT}: a couple broke; a member who was not a lover is back in {@code team}. Private to them. */
    record CoupleLeft(String gameId, int couple, String playerId, String team) implements CoreEvent {
    }

    /**
     * {@code COUPLE_MESSAGE}: a lover wrote to the other one ({@code SEND_COUPLE_MESSAGE}). For both lovers.
     *
     * @param playerId    the writer
     * @param recipientId the other lover
     */
    record CoupleMessage(String gameId, int couple, String playerId, String recipientId, String text)
            implements CoreEvent {
    }

    /**
     * {@code ROLE_GUESSED}: Kira named the role of a player ({@code GUESS}), right or wrong: if right, the target dies
     * at dawn. Private to Kira.
     */
    record RoleGuessed(String gameId, String playerId, String target, String role) implements CoreEvent {
    }

    /** {@code PREY_CHOSEN}: the white werewolf chose a prey, who dies at dawn ({@code DEVOUR}). Private to them. */
    record PreyChosen(String gameId, String playerId, String target) implements CoreEvent {
    }

    /**
     * {@code INFECTION_ARMED}: the infect father armed his infection ({@code INFECT}): the victim of the werewolves will
     * be infected instead of killed. Private to him.
     */
    record InfectionArmed(String gameId, String playerId) implements CoreEvent {
    }

    /**
     * {@code PLAYER_INFECTED}: at dawn, the victim of the werewolves was infected instead of killed: they play with the
     * werewolves (mark, night speed), in the werewolf team unless in a couple. Private to that player.
     */
    record PlayerInfected(String gameId, String playerId) implements CoreEvent {
    }

    /** {@code INFECTION_ANNOUNCED}: somebody was infected, nobody named. Public. */
    record InfectionAnnounced(String gameId) implements CoreEvent {
    }

    /** {@code MAP_NOT_FOUND}: answer to {@code GET_MAP} for an unknown map set. */
    record MapNotFound(String map, String reason) implements CoreEvent {
    }

    /** {@code ROLE_LIST}: every role the core knows, sorted by name. */
    record RoleList(List<RoleSummary> roles) implements CoreEvent {

        /**
         * @param name         name to use in the {@code roles} of {@code CREATE_GAME}
         * @param baseTeam     team of the player at the start of the game
         * @param defaultSpeed speed of the player at the start of the game: moves allowed per phase; {@code null}
         *                     from an older core
         * @param abilities    capabilities of the role
         */
        public record RoleSummary(String name, String baseTeam, Integer defaultSpeed,
                                  List<AbilitySummary> abilities) {

            /** Without default speed, as an older core sends it. */
            public RoleSummary(String name, String baseTeam, List<AbilitySummary> abilities) {
                this(name, baseTeam, null, abilities);
            }
        }

        /**
         * @param name        name to use in {@code USE_ABILITY}
         * @param description what the ability does
         * @param limit       how often the role may use it, e.g. {@code 1 per phase}; {@code passive} for a passive
         *                    one
         * @param passive     whether the game applies it on its own (e.g. {@code NIGHT_SPEED}): it cannot be used;
         *                    {@code false} when missing (older core)
         */
        public record AbilitySummary(String name, String description, String limit, Boolean passive) {

            public AbilitySummary {
                passive = Boolean.TRUE.equals(passive);
            }

            /** An active ability, as an older core sends it. */
            public AbilitySummary(String name, String description, String limit) {
                this(name, description, limit, false);
            }
        }
    }
}
