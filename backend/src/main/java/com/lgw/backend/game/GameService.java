package com.lgw.backend.game;

import com.lgw.backend.core.CoreCommandSender;
import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.CoreUnavailableException;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.game.GameExceptions.EventRejectedException;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import com.lgw.backend.game.GameExceptions.NotAllowedException;
import com.lgw.backend.map.GameMap;
import com.lgw.backend.map.MapService;
import com.lgw.backend.role.GameRole;
import com.lgw.backend.role.RoleService;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs games through the core.
 *
 * <p>The core is the referee: the backend sends it commands ({@code CREATE_GAME}, {@code MOVE_PLAYER},
 * {@code USE_ABILITY}, and the admin {@code KILL_PLAYER}) and keeps a copy of each game, updated from the core's
 * messages only. The protocol is asynchronous, so each operation waits for the matching message:
 * <ul>
 *   <li>a creation waits for {@code GAME_CREATED} / {@code GAME_REJECTED} with its game id;</li>
 *   <li>an event waits for its outcome ({@code PLAYER_KILLED} of its target with cause {@code ADMIN} for an admin
 *       kill, {@code PLAYER_MARKED} of its player for a mark, {@code VOTE_CAST} of its player for a vote,
 *       {@code ROLE_SEEN} for {@code SEE}, {@code PLAYER_PROTECTED} for {@code PROTECT}, {@code LONERS_SPOTTED} for
 *       {@code SPOT_LONERS}, {@code PLAYERS_COUNTED} for {@code COUNT_PLAYERS}, {@code PLAYER_KILLED} with cause {@code ASSASSIN} of its killer for {@code ASSASSINATE},
 *       {@code PLAYER_REVIVED} of its witch for {@code RESURRECT}, {@code PLAYER_MOVED} of its player), or the next {@code EVENT_REJECTED} of its type in
 *       its game: the core
 *       answers the events of a game in the order it received them;</li>
 *   <li>a query of the marks ({@code GET_MARKS}) waits for the next {@code MARKS} / {@code QUERY_REJECTED} of its
 *       game: the core answers them in order too.</li>
 * </ul>
 * Messages nobody waits for ({@code PHASE_CHANGED}, {@code VOTE_RESULT}, {@code IDIOT_REVEALED},
 * {@code ROLE_ANNOUNCED}, {@code CORPSE_APPEARED}, {@code CORPSE_REMOVED}, the {@code PLAYER_KILLED} of a player
 * eliminated by the vote or killed by the werewolves at the end of the night, {@code GAME_ENDED},
 * {@code CORE_SHUTDOWN}) update the games as they come.
 *
 * <p>At night, after each move, death and at nightfall, the backend asks the core again where a single player
 * stands ({@code SPOT_LONERS}) for each living Warwick, and how many players stand on each place
 * ({@code COUNT_PLAYERS}) for each living little girl, so what they know follows the night on its own.
 *
 * <p>Every change of a game (creation, move, mark, kill, phase, end, interruption) is announced to the change
 * listeners ({@link #addChangeListener}), e.g. to push it to the players.
 *
 * <p>At each connection, the backend asks the core which games it runs ({@code LIST_GAMES}): those it no longer knows
 * (it crashed, or they ended while the connection was down) are interrupted.
 *
 * <p>A game that is over stays readable for a while (the retention), then is forgotten when another one starts.
 *
 * <p>Each game keeps a copy of its map set, taken from the {@link MapService} when the game starts, so the
 * frontend can draw it even if the core's map sets change later.
 */
public class GameService implements CoreEventListener {

    private static final Logger log = LoggerFactory.getLogger(GameService.class);

    private record PendingCreation(List<String> players, Map<String, PlayerProfile> profiles, String createdBy,
                                   boolean compositionVisible, boolean teamsVisible,
                                   CompletableFuture<GameView> result) {
    }

    /**
     * An event sent to the core and not answered yet.
     *
     * @param type    {@link CoreEvent#KILL_PLAYER}, {@link CoreEvent#MOVE_PLAYER} or {@link CoreEvent#USE_ABILITY}
     * @param player  the target of an admin kill, the player who moves, or the player who uses an ability
     * @param ability the ability used, for {@link CoreEvent#USE_ABILITY} ({@code null} otherwise)
     * @param target  the target of the ability, if any
     */
    private record PendingEvent(String type, String player, String ability, String target,
                                CompletableFuture<GameView> result, boolean unattended) {

        PendingEvent(String type, String player) {
            this(type, player, null, null, new CompletableFuture<>(), false);
        }

        PendingEvent(String type, String player, String ability, String target, CompletableFuture<GameView> result) {
            this(type, player, ability, target, result, false);
        }
    }

    /**
     * Shortest day or night the core accepts, in seconds ({@code ConfigurationValidator.MIN_PHASE_DURATION_SECONDS}
     * of the core). The API refuses shorter ones before asking the core.
     */
    public static final int MIN_PHASE_DURATION_SECONDS = 60;

    /** How long a game that is over stays readable, by default. */
    static final Duration DEFAULT_RETENTION = Duration.ofHours(6);

    /** The ability whose acceptance is answered by {@code VOTE_CAST}. */
    static final String VOTE = "VOTE";
    /** The ability of the werewolves, whose acceptance is answered by {@code PLAYER_MARKED}. */
    static final String MARK = "MARK";
    /** The ability of the seers, whose acceptance is answered by {@code ROLE_SEEN}. */
    static final String SEE = "SEE";
    /** The ability of the bodyguard, whose acceptance is answered by {@code PLAYER_PROTECTED}. */
    static final String PROTECT = "PROTECT";
    /** The ability of Warwick, whose acceptance is answered by {@code LONERS_SPOTTED}. */
    static final String SPOT_LONERS = "SPOT_LONERS";
    /** The ability of the little girl, whose acceptance is answered by {@code PLAYERS_COUNTED}. */
    static final String COUNT_PLAYERS = "COUNT_PLAYERS";
    /**
     * The abilities the backend uses by itself during the night, for the players whose role has them, with the role
     * known to have each one when the stored roles do not tell.
     */
    private static final Map<String, String> NIGHT_SENSES = Map.of(SPOT_LONERS, "warwick", COUNT_PLAYERS, "little_girl");
    /** The ability of the assassin, whose acceptance is answered by {@code PLAYER_KILLED} with cause {@code ASSASSIN}. */
    static final String ASSASSINATE = "ASSASSINATE";
    /** The ability of the witch, whose acceptance is answered by {@code PLAYER_REVIVED}. */
    static final String RESURRECT = "RESURRECT";
    /** The ability of the dead hunter, whose acceptance is answered by {@code PLAYER_KILLED} with cause {@code HUNTER}. */
    static final String SHOOT = "SHOOT";
    /** The ability of the cupid, whose acceptance is answered by the {@code COUPLE_FORMED} of both lovers. */
    public static final String PAIR = "PAIR";
    /** The ability of Kira, whose acceptance is answered by {@code ROLE_GUESSED}. */
    static final String GUESS = "GUESS";
    /** The ability of the white werewolf, whose acceptance is answered by {@code PREY_CHOSEN}. */
    static final String DEVOUR = "DEVOUR";
    /** The ability of the infect father, whose acceptance is answered by {@code INFECTION_ARMED}. */
    static final String INFECT = "INFECT";
    /** The ability of the trickster werewolf, whose acceptance is answered by {@code PLACE_SCATTERED}. */
    static final String TELEPORT = "TELEPORT";
    /** Longest message of the chat of a couple, in characters ({@code Game.MAX_COUPLE_MESSAGE_LENGTH} of the core). */
    public static final int MAX_COUPLE_MESSAGE_LENGTH = 500;
    /** The roles that mark with the werewolves, when the stored roles are not known. */
    private static final Set<String> KNOWN_MARKERS = Set.of("werewolf", "warwick", "infect_father",
            "trickster_werewolf", "white_werewolf");

    private final CoreCommandSender sender;
    private final MapService maps;
    private final Function<String, Optional<GameRole>> roles;
    private final Duration responseTimeout;
    private final Clock clock;
    private final Supplier<String> idGenerator;
    private final Duration retention;

    private final Map<String, Game> games = new ConcurrentHashMap<>();
    private final Map<String, PendingCreation> pendingCreations = new ConcurrentHashMap<>();
    /** Events sent and not answered yet, per game, in sending order. Each deque is guarded by itself. */
    private final Map<String, Deque<PendingEvent>> pendingEvents = new ConcurrentHashMap<>();
    /** {@code GET_MARKS} sent and not answered yet, per game, in sending order. Each deque is guarded by itself. */
    private final Map<String, Deque<CompletableFuture<GameMarks>>> pendingMarks = new ConcurrentHashMap<>();
    private final List<Consumer<String>> changeListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<FinishedGame>> endListeners = new CopyOnWriteArrayList<>();

    /** Without the roles: the night speed of the werewolves ({@code NIGHT_SPEED}) is not shown. */
    public GameService(CoreCommandSender sender, MapService maps, Duration responseTimeout) {
        this(sender, maps, NO_ROLES, responseTimeout);
    }

    /** @param roles the stored roles, to apply the passive abilities of each player (e.g. {@code NIGHT_SPEED}) */
    public GameService(CoreCommandSender sender, MapService maps, RoleService roles, Duration responseTimeout) {
        this(sender, maps, roles, responseTimeout, () -> UUID.randomUUID().toString());
    }

    /** @param idGenerator ids of the new games (see {@link com.lgw.backend.deploy.VersionedIds}) */
    public GameService(CoreCommandSender sender, MapService maps, RoleService roles, Duration responseTimeout,
                       Supplier<String> idGenerator) {
        this(sender, maps, roles, responseTimeout, idGenerator, DEFAULT_RETENTION);
    }

    /** @param retention how long a game that is over stays readable */
    public GameService(CoreCommandSender sender, MapService maps, RoleService roles, Duration responseTimeout,
                       Supplier<String> idGenerator, Duration retention) {
        this(sender, maps, roles::findStored, responseTimeout, Clock.systemUTC(), idGenerator, retention);
    }

    private GameService(CoreCommandSender sender, MapService maps, Function<String, Optional<GameRole>> roles,
                        Duration responseTimeout) {
        this(sender, maps, roles, responseTimeout, Clock.systemUTC(), () -> UUID.randomUUID().toString());
    }

    GameService(CoreCommandSender sender, MapService maps, Duration responseTimeout, Clock clock,
                Supplier<String> idGenerator) {
        this(sender, maps, NO_ROLES, responseTimeout, clock, idGenerator);
    }

    /** @param roles finds a stored role by name, without asking the core */
    GameService(CoreCommandSender sender, MapService maps, Function<String, Optional<GameRole>> roles,
                Duration responseTimeout, Clock clock, Supplier<String> idGenerator) {
        this(sender, maps, roles, responseTimeout, clock, idGenerator, DEFAULT_RETENTION);
    }

    GameService(CoreCommandSender sender, MapService maps, Function<String, Optional<GameRole>> roles,
                Duration responseTimeout, Clock clock, Supplier<String> idGenerator, Duration retention) {
        this.sender = sender;
        this.maps = maps;
        this.roles = roles;
        this.responseTimeout = responseTimeout;
        this.clock = clock;
        this.idGenerator = idGenerator;
        this.retention = retention;
    }

    private static final Function<String, Optional<GameRole>> NO_ROLES = name -> Optional.empty();

    /**
     * Sends a game configuration to the core, with the default move cooldown: the core validates it and starts the
     * game.
     *
     * @param map                  name of the map set to play on
     * @param players              unique ids of the players
     * @param roles                number of players per role name, e.g. {@code {"villager": 3, "werewolf": 2}}
     * @param phaseDurationSeconds duration of a day and of a night, in seconds
     * @param createdBy            id of the player creating the game, may be {@code null}
     * @return the running game, with the role, the team and the starting place the core gave to each player
     * @throws GameRejectedException    if the core refused the configuration (unknown map or role, wrong player
     *                                  count…)
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView createGame(String map, List<String> players, Map<String, Integer> roles,
                               int phaseDurationSeconds, String createdBy) {
        return createGame(map, players, roles, phaseDurationSeconds, createdBy, null);
    }

    /**
     * Same as {@link #createGame(String, List, Map, int, String)}, with how each player is shown.
     *
     * @param profiles name and avatar of each player id (Discord); may be {@code null}: the ids are shown
     */
    public GameView createGame(String map, List<String> players, Map<String, Integer> roles,
                               int phaseDurationSeconds, String createdBy, Map<String, PlayerProfile> profiles) {
        return createGame(map, players, roles, phaseDurationSeconds,
                MoveCooldown.resolve(null, MoveCooldown.DEFAULT_SECONDS, phaseDurationSeconds), createdBy, profiles,
                true);
    }

    /**
     * Same as {@link #createGame(String, List, Map, int, String, Map)}, choosing the move cooldown and whether the
     * players see the roles still in play. The core does not know the latter: only the backend applies it.
     *
     * @param moveCooldownSeconds minimum time between two moves of a player, in seconds (see {@link MoveCooldown})
     * @param compositionVisible whether the players see, while the game runs, how many living players have each
     *                           role ({@link GameView#rolesInPlay()})
     */
    public GameView createGame(String map, List<String> players, Map<String, Integer> roles,
                               int phaseDurationSeconds, int moveCooldownSeconds, String createdBy,
                               Map<String, PlayerProfile> profiles, boolean compositionVisible) {
        return createGame(map, players, roles, phaseDurationSeconds, moveCooldownSeconds, createdBy, profiles,
                compositionVisible, false);
    }

    /**
     * Same as {@link #createGame(String, List, Map, int, int, String, Map, boolean)}, choosing what a hidden
     * composition still tells.
     *
     * @param teamsVisible whether the players see how many of them each team still has ({@link GameView#teamsInPlay()}),
     *                     even if the composition is hidden
     */
    public GameView createGame(String map, List<String> players, Map<String, Integer> roles,
                               int phaseDurationSeconds, int moveCooldownSeconds, String createdBy,
                               Map<String, PlayerProfile> profiles, boolean compositionVisible,
                               boolean teamsVisible) {
        return createGame(map, players, roles, phaseDurationSeconds, moveCooldownSeconds, createdBy, profiles,
                compositionVisible, teamsVisible, false);
    }

    /**
     * Same as {@link #createGame(String, List, Map, int, int, String, Map, boolean, boolean)}, choosing whether there
     * is a random couple.
     *
     * @param randomCouple whether the core makes two players drawn at random lovers from the start; the roles must then
     *                     have no cupid
     */
    public GameView createGame(String map, List<String> players, Map<String, Integer> roles,
                               int phaseDurationSeconds, int moveCooldownSeconds, String createdBy,
                               Map<String, PlayerProfile> profiles, boolean compositionVisible,
                               boolean teamsVisible, boolean randomCouple) {
        String gameId = idGenerator.get();
        CompletableFuture<GameView> result = new CompletableFuture<>();
        pendingCreations.put(gameId, new PendingCreation(List.copyOf(players),
                profiles == null ? Map.of() : new HashMap<>(profiles), createdBy, compositionVisible, teamsVisible, result));
        try {
            sender.send(new CoreCommand.CreateGame(gameId, map, players, roles, phaseDurationSeconds,
                    moveCooldownSeconds, randomCouple));
            log.info("Game {} sent to core: map {}, {} players, roles {}, phases of {} s, {} s between moves",
                    gameId, map, players.size(), roles, phaseDurationSeconds, moveCooldownSeconds);
            return await(result);
        } catch (IOException e) {
            throw new CoreUnavailableException("Cannot reach the core: " + e.getMessage(), e);
        } finally {
            pendingCreations.remove(gameId);
        }
    }

    /**
     * Administration command: the core kills a player whatever the phase. A dead player leaves the map.
     *
     * @return the game once the core accepted the kill. If the kill ends the game, the end
     *         ({@code GAME_ENDED}) follows right after and may not be in this view yet.
     * @throws GameNotFoundException    if the game is unknown
     * @throws EventRejectedException   if the game is over, or the core refused the kill (unknown or dead target…)
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView killPlayer(String gameId, String target) {
        return submitEvent(gameId, new PendingEvent(CoreEvent.KILL_PLAYER, target),
                new CoreCommand.KillPlayer(gameId, target));
    }

    /**
     * The player leaves every running game where they are alive (they joined another lobby): the core kills them
     * there (an admin kill), and their death is announced with their role (cause {@link GameView#LEFT}). Best
     * effort: a game where the core refuses or does not answer is skipped (and logged).
     *
     * @return the ids of the games they left
     */
    public List<String> leaveRunningGames(String playerId) {
        List<String> left = new ArrayList<>();
        for (Game game : games.values()) {
            if (!game.leave(playerId)) {
                continue;
            }
            try {
                killPlayer(game.id(), playerId);
                left.add(game.id());
                log.info("Game {}: player {} left the game for another lobby", game.id(), playerId);
            } catch (RuntimeException e) {
                game.cancelLeave(playerId);
                log.warn("Game {}: player {} could not leave the game: {}", game.id(), playerId, e.getMessage());
            }
        }
        return left;
    }

    /**
     * A player uses an ability of their role, e.g. a werewolf's {@code MARK} on a player of their place, at night,
     * or {@code VOTE} against a living player, by day. The core checks the role, the phase, the target and the
     * usage limit. A mark is answered by {@code PLAYER_MARKED}: nobody dies right away, the most marked player
     * dies when the night ends (see {@link #getMarks}). A vote is answered by {@code VOTE_CAST}; its target stays
     * secret (only the voter sees it) until the end of the day.
     *
     * @param target targeted player, may be {@code null} for an ability without target
     * @return the game once the core accepted it. If it ends the game, the end ({@code GAME_ENDED}) follows
     *         right after and may not be in this view yet.
     * @throws NotAllowedException      if the player is not a living player of the game
     * @throws EventRejectedException   if the game is over, or the core refused it (wrong role or phase, target
     *                                  elsewhere or dead, limit reached…)
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView useAbility(String gameId, String playerId, String ability, String target) {
        return useAbility(gameId, playerId, ability, target, null, null, null);
    }

    /**
     * Same as {@link #useAbility(String, String, String, String)}, with the extra targets of some abilities. A dead
     * player may only use the ability the core told them they still have ({@code SHOOT}, during the phase of their
     * death and the next one).
     *
     * @param secondTarget the second lover, for {@code PAIR}
     * @param role         the role named, for {@code GUESS}
     * @param place        the place whose players are sent elsewhere, for {@code TELEPORT}
     */
    public GameView useAbility(String gameId, String playerId, String ability, String target, String secondTarget,
                               String role, String place) {
        Game game = find(gameId);
        if (!game.hasPlayer(playerId)) {
            throw new NotAllowedException("you are not a player of this game");
        }
        if (!game.isAlive(playerId) && !game.canUseWhenDead(playerId, ability)) {
            throw new NotAllowedException(SHOOT.equals(ability)
                    ? "too late: the shot is only possible during the phase of your death and the next one"
                    : "dead players cannot use abilities");
        }
        if (RESURRECT.equals(ability) && target != null && !game.hasCorpse(target)) {
            // The core still knows a reported corpse: the backend took it away.
            throw new EventRejectedException("there is no corpse of this player to bring back to life");
        }
        return submitEvent(gameId,
                new PendingEvent(CoreEvent.USE_ABILITY, playerId, ability, target, new CompletableFuture<>()),
                new CoreCommand.UseAbility(gameId, playerId, ability, target, secondTarget, role, place));
    }

    /**
     * A living lover writes to the other one, on the chat of their couple (any phase, unlimited).
     *
     * @return the game once the core accepted it, with the message
     * @throws NotAllowedException      if the player is not a living lover of the game
     * @throws EventRejectedException   if the text is blank or too long, the game is over, or the core refused it
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView sendCoupleMessage(String gameId, String playerId, String text) {
        Game game = find(gameId);
        if (!game.hasPlayer(playerId)) {
            throw new NotAllowedException("you are not a player of this game");
        }
        if (!game.isLivingLover(playerId)) {
            throw new NotAllowedException("only a living lover can write to the other one");
        }
        if (text == null || text.isBlank()) {
            throw new EventRejectedException("message is empty");
        }
        if (text.length() > MAX_COUPLE_MESSAGE_LENGTH) {
            throw new EventRejectedException("message is too long (at most " + MAX_COUPLE_MESSAGE_LENGTH + " characters)");
        }
        return submitEvent(gameId, new PendingEvent(CoreEvent.SEND_COUPLE_MESSAGE, playerId),
                new CoreCommand.SendCoupleMessage(gameId, playerId, text));
    }

    /**
     * A living player votes to skip the rest of the current phase, or withdraws their vote. When every living player
     * voted, the core ends the phase at once ({@code PHASE_CHANGED} follows).
     *
     * @return the game once the core accepted the vote
     * @throws NotAllowedException      if they are not a player of the game
     * @throws EventRejectedException   if the player is dead or the game is over
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView voteToSkipPhase(String gameId, String playerId, boolean skip) {
        if (!find(gameId).hasPlayer(playerId)) {
            throw new NotAllowedException("you are not a player of this game");
        }
        return submitEvent(gameId, new PendingEvent(CoreEvent.SKIP_PHASE, playerId),
                new CoreCommand.SkipPhase(gameId, playerId, skip));
    }

    /**
     * The mayor chooses who is eliminated among the most voted players of a tied vote. The day then ends at once.
     *
     * @return the game once the core accepted the choice
     * @throws NotAllowedException      if they are not a player of the game
     * @throws EventRejectedException   if they are not the mayor, there is no tie, or the target is not one of the tied
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView breakTie(String gameId, String playerId, String target) {
        if (!find(gameId).hasPlayer(playerId)) {
            throw new NotAllowedException("you are not a player of this game");
        }
        return submitEvent(gameId, new PendingEvent(CoreEvent.BREAK_TIE, playerId),
                new CoreCommand.BreakTie(gameId, playerId, target));
    }

    /**
     * The dead mayor, once their corpse is gone, makes {@code target} the new mayor.
     *
     * @return the game once the core accepted the choice
     * @throws NotAllowedException      if they are not a player of the game
     * @throws EventRejectedException   if they are not the mayor, it is too early, or the target is dead
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView nameSuccessor(String gameId, String playerId, String target) {
        if (!find(gameId).hasPlayer(playerId)) {
            throw new NotAllowedException("you are not a player of this game");
        }
        return submitEvent(gameId, new PendingEvent(CoreEvent.NAME_SUCCESSOR, playerId),
                new CoreCommand.NameSuccessor(gameId, playerId, target));
    }

    /**
     * {@code reporterId} reports the corpse of {@code dead}, lying on their place: the death is announced to everybody
     * with the role, and the corpse is taken away. Handled by the backend; the core is only told that the corpse is gone
     * (a dead mayor may then name their successor).
     *
     * @return the game with the announcement
     * @throws GameNotFoundException  if the game is unknown
     * @throws NotAllowedException    if the reporter is not a player of the game
     * @throws EventRejectedException if the game is over, the reporter is dead, no corpse of {@code dead} lies on
     *                                their place, or it appeared too recently ({@link Game#REPORT_DELAY})
     */
    public GameView reportCorpse(String gameId, String reporterId, String dead) {
        Game game = find(gameId);
        if (!game.hasPlayer(reporterId)) {
            throw new NotAllowedException("you are not a player of this game");
        }
        game.report(reporterId, dead, clock.instant());
        changed(gameId);
        log.info("Game {}: {} reported the corpse of {}", gameId, reporterId, dead);
        try {
            sender.send(new CoreCommand.RemoveCorpse(gameId, dead));
        } catch (IOException e) {
            // The core takes the corpse away by itself, one day after the death.
            log.warn("Game {}: could not tell the core that a corpse was reported: {}", gameId, e.getMessage());
        }
        return game.view();
    }

    /**
     * Asks the core to move a player to an adjacent place.
     *
     * @return the game once the core accepted the move
     * @throws GameNotFoundException    if the game is unknown
     * @throws EventRejectedException   if the game is over, or the core refused the move (not adjacent, place
     *                                  full, dead player, no move left this phase, moved less than the move cooldown ago…)
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView movePlayer(String gameId, String playerId, String destination) {
        return submitEvent(gameId, new PendingEvent(CoreEvent.MOVE_PLAYER, playerId),
                new CoreCommand.MovePlayer(gameId, playerId, destination));
    }

    /**
     * Asks the core for the marks of the werewolves during the current night ({@code GET_MARKS}). The answer takes
     * into account every event sent before for this game, e.g. a mark that was just accepted.
     *
     * @throws GameNotFoundException    if the game is unknown
     * @throws EventRejectedException   if the game is over (the core no longer knows it)
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameMarks getMarks(String gameId) {
        Game game = find(gameId);
        if (game.status() != GameStatus.RUNNING) {
            throw new EventRejectedException("game is over");
        }
        CompletableFuture<GameMarks> result = new CompletableFuture<>();
        Deque<CompletableFuture<GameMarks>> queue = pendingMarks.computeIfAbsent(gameId, id -> new ArrayDeque<>());
        try {
            // Queue and send together, so the queue order is the order of the core's answers.
            synchronized (queue) {
                queue.addLast(result);
                sender.send(new CoreCommand.GetMarks(gameId));
            }
            return await(result);
        } catch (IOException e) {
            throw new CoreUnavailableException("Cannot reach the core: " + e.getMessage(), e);
        } finally {
            synchronized (queue) {
                queue.remove(result);
            }
        }
    }

    public GameView getGame(String gameId) {
        return find(gameId).view();
    }

    /** The game, or empty if unknown. */
    public Optional<GameView> findGame(String gameId) {
        return Optional.ofNullable(games.get(gameId)).map(Game::view);
    }

    /**
     * {@code listener} receives the id of each game that changed. It is called on the thread reading the core's
     * messages: it must return quickly.
     */
    public void addChangeListener(Consumer<String> listener) {
        changeListeners.add(listener);
    }

    /**
     * {@code listener} receives each game that ended with its result (not those interrupted), on the thread reading the
     * core's messages: it must return quickly.
     */
    public void addEndListener(Consumer<FinishedGame> listener) {
        endListeners.add(listener);
    }

    /**
     * The map set of a game, as it was when the game started.
     *
     * @throws GameNotFoundException if the game is unknown
     */
    public GameMap getGameMap(String gameId) {
        Game game = find(gameId);
        GameMap map = game.map();
        if (map == null) {
            // The stored maps were not loaded when the game started: take it now.
            map = maps.getMap(game.mapName());
            game.attachMap(map);
        }
        return map;
    }

    /** Who hears whom in each running game, most recent game first. */
    public List<VoiceGroups> voiceGroups() {
        return games.values().stream()
                .filter(game -> game.status() == GameStatus.RUNNING)
                .sorted(Comparator.comparing(Game::createdAt).reversed())
                .map(Game::voiceGroups)
                .toList();
    }

    /** Every game known by the backend, most recent first. */
    public List<GameView> listGames() {
        return games.values().stream()
                .map(Game::view)
                .sorted(Comparator.comparing(GameView::createdAt).reversed())
                .toList();
    }

    /**
     * At night, uses the {@link #NIGHT_SENSES} again for every living player whose role has one (Warwick, the little
     * girl), so that what they know follows the moves and deaths of the night without them asking. Sent on its own
     * thread: never from the thread reading the core's messages.
     */
    private void refreshNightSenses(String gameId) {
        Game game = games.get(gameId);
        if (game == null || game.status() != GameStatus.RUNNING || game.phase() != Phase.NIGHT) {
            return;
        }
        List<CoreCommand.UseAbility> uses = game.livingRoles().entrySet().stream()
                .flatMap(entry -> NIGHT_SENSES.keySet().stream()
                        .filter(ability -> hasNightSense(entry.getValue(), ability))
                        .map(ability -> new CoreCommand.UseAbility(gameId, entry.getKey(), ability, null)))
                .toList();
        if (uses.isEmpty()) {
            return;
        }
        Thread.ofVirtual().name("night-senses-" + gameId).start(() -> uses.forEach(use ->
                sendUnattended(gameId, new PendingEvent(CoreEvent.USE_ABILITY, use.playerId(), use.ability(), null,
                        new CompletableFuture<>(), true), use)));
    }

    /** Whether the role has one of the {@link #NIGHT_SENSES}, as far as the stored roles tell. */
    private boolean hasNightSense(String role, String ability) {
        return role != null && roles.apply(role).map(found -> found.has(ability))
                .orElse(NIGHT_SENSES.get(ability).equals(role));
    }

    /**
     * Sends an event nobody waits for, queued like the others so that the core's answers keep matching the events in
     * order. Its answer only updates the game; a refusal is logged.
     */
    private void sendUnattended(String gameId, PendingEvent pending, CoreCommand command) {
        Deque<PendingEvent> queue = pendingEvents.computeIfAbsent(gameId, id -> new ArrayDeque<>());
        synchronized (queue) {
            queue.addLast(pending);
            try {
                sender.send(command);
            } catch (IOException e) {
                queue.remove(pending);
                log.debug("Game {}: could not send {}: {}", gameId, command, e.getMessage());
            }
        }
    }

    private GameView submitEvent(String gameId, PendingEvent pending, CoreCommand command) {
        Game game = find(gameId);
        if (game.status() != GameStatus.RUNNING) {
            throw new EventRejectedException("game is over");
        }
        Deque<PendingEvent> queue = pendingEvents.computeIfAbsent(gameId, id -> new ArrayDeque<>());
        try {
            // Queue and send together, so the queue order is the order the core receives the events.
            synchronized (queue) {
                queue.addLast(pending);
                sender.send(command);
            }
            return await(pending.result());
        } catch (IOException e) {
            throw new CoreUnavailableException("Cannot reach the core: " + e.getMessage(), e);
        } finally {
            synchronized (queue) {
                queue.remove(pending);
            }
        }
    }

    // --- Messages from the core (reader thread) ---

    @Override
    public void onEvent(CoreEvent event) {
        switch (event) {
            case CoreEvent.GameCreated created -> onGameCreated(created);
            case CoreEvent.GameRejected rejected -> onGameRejected(rejected);
            case CoreEvent.PlayerKilled killed -> onPlayerKilled(killed);
            case CoreEvent.PlayerMarked marked -> onPlayerMarked(marked);
            case CoreEvent.Marks marks -> onMarks(marks);
            case CoreEvent.QueryRejected rejected -> onQueryRejected(rejected);
            case CoreEvent.PlayerMoved moved -> onPlayerMoved(moved);
            case CoreEvent.PhaseChanged changed -> onPhaseChanged(changed);
            case CoreEvent.VoteCast cast -> onVoteCast(cast);
            case CoreEvent.PhaseSkipVoted voted -> onPhaseSkipVoted(voted);
            case CoreEvent.VoteResult result -> onVoteResult(result);
            case CoreEvent.MayorElected elected -> onMayorElected(elected);
            case CoreEvent.TieBreakStarted started -> onTieBreakStarted(started);
            case CoreEvent.SuccessionOpened opened -> onSuccessionOpened(opened);
            case CoreEvent.MayorNamed named -> onMayorNamed(named);
            case CoreEvent.RoleSeen seen -> onRoleSeen(seen);
            case CoreEvent.RoleAnnounced announced -> onRoleAnnounced(announced);
            case CoreEvent.PlayerProtected protection -> onPlayerProtected(protection);
            case CoreEvent.PlayerTeleported teleported -> onPlayerTeleported(teleported);
            case CoreEvent.PlaceScattered scattered -> onPlaceScattered(scattered);
            case CoreEvent.PlacesEnlarged enlarged -> onPlacesEnlarged(enlarged);
            case CoreEvent.IdiotRevealed revealed -> onIdiotRevealed(revealed);
            case CoreEvent.LonersSpotted spotted -> onLonersSpotted(spotted);
            case CoreEvent.PlayersCounted counted -> onPlayersCounted(counted);
            case CoreEvent.CorpseAppeared corpse -> onCorpseAppeared(corpse);
            case CoreEvent.CorpseRemoved corpse -> onCorpseRemoved(corpse);
            case CoreEvent.PlayerRevived revived -> onPlayerRevived(revived);
            case CoreEvent.EventRejected rejected -> onEventRejected(rejected);
            case CoreEvent.GameEnded ended -> onGameEnded(ended);
            case CoreEvent.Error error -> log.warn("Core reported an error: {}", error.reason());
            case CoreEvent.CoreShutdown shutdown -> onCoreShutdown(shutdown);
            case CoreEvent.GameList list -> onGameList(list);
            case CoreEvent.DeathAbilityAvailable available -> onDeathAbilityAvailable(available);
            case CoreEvent.MarksCounted counted -> onMarksCounted(counted);
            case CoreEvent.BearGrowled growled -> onBearGrowled(growled);
            case CoreEvent.CoupleFormed formed -> onCoupleFormed(formed);
            case CoreEvent.CoupleJoined joined -> onCoupleJoined(joined);
            case CoreEvent.CoupleLeft left -> onCoupleLeft(left);
            case CoreEvent.CoupleMessage message -> onCoupleMessage(message);
            case CoreEvent.RoleGuessed guessed -> onRoleGuessed(guessed);
            case CoreEvent.PreyChosen prey -> onPreyChosen(prey);
            case CoreEvent.InfectionArmed armed -> onInfectionArmed(armed);
            case CoreEvent.PlayerInfected infected -> onPlayerInfected(infected);
            case CoreEvent.InfectionAnnounced announced -> onInfectionAnnounced(announced);
            case CoreEvent.MapList _, CoreEvent.MapDetails _, CoreEvent.MapNotFound _, CoreEvent.RoleList _ -> {
                // Map and role answers: handled by MapService and RoleService.
            }
        }
    }

    @Override
    public void onCoreConnected() {
        // Must not block the reader thread. An older core answers with an ERROR: the games then stay as they are.
        Thread.ofVirtual().name("game-list").start(() -> {
            try {
                sender.send(new CoreCommand.ListGames());
            } catch (IOException e) {
                log.warn("Cannot ask the core for its running games: {}", e.getMessage());
            }
        });
    }

    @Override
    public void onCoreDisconnected(String reason) {
        failAllPending("connection to core lost (" + reason + ")");
    }

    private void onGameCreated(CoreEvent.GameCreated event) {
        PendingCreation pending = pendingCreations.get(event.gameId());
        Game.Start start = new Game.Start(event.map(), event.roles(), event.teams(), event.speeds(),
                event.positions(), Phase.of(event.phase()), event.day(),
                Duration.ofSeconds(event.phaseDurationSeconds()), Duration.ofSeconds(event.moveCooldownSeconds()),
                nightRunners(event.roles()), markers(event.roles()));
        Game game = new Game(event.gameId(),
                pending == null ? null : pending.createdBy(),
                clock.instant(),
                maps.findStored(event.map()).orElse(null),
                pending == null ? null : pending.players(),
                start,
                pending == null ? null : pending.profiles(),
                pending == null || pending.compositionVisible(),
                pending != null && pending.teamsVisible());
        forgetOldGames();
        games.put(game.id(), game);
        changed(game.id());
        log.info("Game {} started on map {}: roles {}, positions {}, {} {}",
                event.gameId(), event.map(), event.roles(), event.positions(), event.phase(), event.day());
        if (pending != null) {
            pending.result().complete(game.view());
        }
    }

    /** The players whose role has {@code NIGHT_SPEED}, as far as the stored roles tell. */
    private Set<String> nightRunners(Map<String, String> playerRoles) {
        return playersWith(playerRoles, GameRole.NIGHT_SPEED, Set.of());
    }

    /** The players whose role has {@code MARK} (the pack), from the stored roles or the known ones. */
    private Set<String> markers(Map<String, String> playerRoles) {
        return playersWith(playerRoles, MARK, KNOWN_MARKERS);
    }

    /** The players whose role has {@code ability}; a role the stored roles do not know has it if {@code known}. */
    private Set<String> playersWith(Map<String, String> playerRoles, String ability, Set<String> known) {
        if (playerRoles == null) {
            return Set.of();
        }
        Set<String> found = new HashSet<>();
        playerRoles.forEach((player, role) -> {
            if (role != null && roles.apply(role).map(stored -> stored.has(ability)).orElse(known.contains(role))) {
                found.add(player);
            }
        });
        return found;
    }

    private void onGameRejected(CoreEvent.GameRejected event) {
        log.info("Game {} rejected by core: {}", event.gameId(), event.reason());
        PendingCreation pending = event.gameId() == null ? null : pendingCreations.get(event.gameId());
        if (pending != null) {
            pending.result().completeExceptionally(new GameRejectedException(event.reason()));
        }
    }

    private void onPlayerKilled(CoreEvent.PlayerKilled event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Player killed in unknown game {}", event.gameId());
            return;
        }
        game.kill(event.playerId(), event.killerId(), event.cause(), Boolean.TRUE.equals(event.infected()), clock.instant());
        changed(event.gameId());
        refreshNightSenses(event.gameId());
        if (event.byVote()) {
            // The end of the day eliminates them: no event waits for it.
            log.info("Game {}: player {} eliminated by the vote", event.gameId(), event.playerId());
        } else if (event.byAssassin()) {
            log.info("Game {}: player {} killed by the assassin {}", event.gameId(), event.playerId(), event.killerId());
            if (event.killerId() != null) {
                completeAbility(event.gameId(), game, event.killerId(), ASSASSINATE);
            }
        } else if (event.byHunter()) {
            log.info("Game {}: player {} shot by the hunter {}", event.gameId(), event.playerId(), event.killerId());
            if (event.killerId() != null) {
                completeAbility(event.gameId(), game, event.killerId(), SHOOT);
            }
        } else if (event.byWerewolves()) {
            // The end of the night kills the most marked player: no event waits for it.
            log.info("Game {}: player {} killed by the werewolves", event.gameId(), event.playerId());
        } else if (CoreEvent.CAUSE_LOVE.equals(event.cause())) {
            // The other lover died: no event waits for it.
            log.info("Game {}: player {} died of grief", event.gameId(), event.playerId());
        } else if (event.killerId() == null) {
            log.info("Game {}: player {} killed by an administrator", event.gameId(), event.playerId());
            completeEvent(event.gameId(), game, pending ->
                    pending.type().equals(CoreEvent.KILL_PLAYER) && pending.player().equals(event.playerId()));
        } else {
            log.info("Game {}: player {} killed by {} ({})", event.gameId(), event.playerId(), event.killerId(),
                    event.cause());
        }
    }

    private void onPlayerMarked(CoreEvent.PlayerMarked event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Player marked in unknown game {}", event.gameId());
            return;
        }
        // Nothing changes in the game itself, but the werewolves follow the marks (GET_MARKS) on each change.
        changed(event.gameId());
        log.info("Game {}: player {} marked by {}", event.gameId(), event.target(), event.playerId());
        completeEvent(event.gameId(), game, pending -> pending.type().equals(CoreEvent.USE_ABILITY)
                && pending.player().equals(event.playerId()) && MARK.equals(pending.ability()));
    }

    private void onMarks(CoreEvent.Marks event) {
        CompletableFuture<GameMarks> pending = takePendingMarks(event.gameId());
        if (pending != null) {
            pending.complete(new GameMarks(event.gameId(), Phase.of(event.phase()), event.day(), event.marks()));
        }
    }

    private void onQueryRejected(CoreEvent.QueryRejected event) {
        log.info("Game {}: {} rejected by core: {}", event.gameId(), event.query(), event.reason());
        if (!CoreEvent.GET_MARKS.equals(event.query())) {
            return;
        }
        CompletableFuture<GameMarks> pending = takePendingMarks(event.gameId());
        if (pending != null) {
            pending.completeExceptionally(new EventRejectedException(event.reason()));
        }
    }

    /** Removes the oldest {@code GET_MARKS} of the game not answered yet. */
    private CompletableFuture<GameMarks> takePendingMarks(String gameId) {
        Deque<CompletableFuture<GameMarks>> queue = gameId == null ? null : pendingMarks.get(gameId);
        if (queue == null) {
            return null;
        }
        synchronized (queue) {
            return queue.pollFirst();
        }
    }

    private void onVoteCast(CoreEvent.VoteCast event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Vote cast in unknown game {}", event.gameId());
            return;
        }
        PendingEvent pending = takePendingEvent(event.gameId(), candidate ->
                candidate.type().equals(CoreEvent.USE_ABILITY) && candidate.player().equals(event.playerId())
                        && VOTE.equals(candidate.ability()));
        // The core keeps the target secret; the backend knows it from the request, if it is still waiting.
        game.vote(event.playerId(), pending == null ? null : pending.target());
        changed(event.gameId());
        log.info("Game {}: player {} voted", event.gameId(), event.playerId());
        if (pending != null) {
            pending.result().complete(game.view());
        }
    }

    /** Anonymous: the log does not name the voter either. */
    private void onPhaseSkipVoted(CoreEvent.PhaseSkipVoted event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Vote to skip the phase in unknown game {}", event.gameId());
            return;
        }
        game.voteToSkip(event.playerId(), event.skip());
        changed(event.gameId());
        log.info("Game {}: a vote to skip the phase was {}", event.gameId(), event.skip() ? "cast" : "withdrawn");
        completeEvent(event.gameId(), game, pending ->
                pending.type().equals(CoreEvent.SKIP_PHASE) && pending.player().equals(event.playerId()));
    }

    private void onVoteResult(CoreEvent.VoteResult event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Vote result in unknown game {}", event.gameId());
            return;
        }
        game.endVote(event.day(), event.votes(), event.eliminatedId(), clock.instant());
        changed(event.gameId());
        log.info("Game {}: vote of day {}: {}, eliminated: {}", event.gameId(), event.day(), event.votes(),
                event.eliminatedId());
        completeEvent(event.gameId(), game, pending -> pending.type().equals(CoreEvent.BREAK_TIE));
    }

    private void onMayorElected(CoreEvent.MayorElected event) {
        update(event.gameId(), "Mayor elected", game ->
                game.electMayor(event.votes(), event.playerId(), clock.instant()));
        log.info("Game {}: mayor elected: {} ({})", event.gameId(), event.playerId(), event.votes());
    }

    private void onTieBreakStarted(CoreEvent.TieBreakStarted event) {
        update(event.gameId(), "Tie break", game ->
                game.startTieBreak(event.tied(), Duration.ofSeconds(event.durationSeconds()), clock.instant()));
        log.info("Game {}: tie between {}, the mayor {} chooses", event.gameId(), event.tied(), event.playerId());
    }

    private void onSuccessionOpened(CoreEvent.SuccessionOpened event) {
        Instant endsAt = clock.instant().plusSeconds(event.durationSeconds());
        update(event.gameId(), "Succession", game -> game.openSuccession(endsAt));
        log.info("Game {}: the dead mayor {} may name their successor", event.gameId(), event.playerId());
    }

    private void onMayorNamed(CoreEvent.MayorNamed event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Mayor named in unknown game {}", event.gameId());
            return;
        }
        game.nameMayor(event.previousId(), event.playerId(), event.random(), clock.instant());
        changed(event.gameId());
        log.info("Game {}: {} succeeds {} as mayor (at random: {})", event.gameId(), event.playerId(),
                event.previousId(), event.random());
        // A choice sent too late is answered by its rejection, not by the draw.
        completeEvent(event.gameId(), game, pending -> !event.random() && pending.type().equals(CoreEvent.NAME_SUCCESSOR)
                && pending.player().equals(event.previousId()));
    }

    private void onRoleSeen(CoreEvent.RoleSeen event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Role seen in unknown game {}", event.gameId());
            return;
        }
        game.see(event.playerId(), event.target(), event.role());
        changed(event.gameId());
        log.info("Game {}: {} saw the role of {}", event.gameId(), event.playerId(), event.target());
        completeAbility(event.gameId(), game, event.playerId(), SEE);
    }

    private void onRoleAnnounced(CoreEvent.RoleAnnounced event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Role announced in unknown game {}", event.gameId());
            return;
        }
        game.announceRole(event.role(), clock.instant());
        changed(event.gameId());
        log.info("Game {}: a chatty seer saw a {}", event.gameId(), event.role());
    }

    private void onPlayerProtected(CoreEvent.PlayerProtected event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Player protected in unknown game {}", event.gameId());
            return;
        }
        game.protect(event.playerId(), event.target());
        changed(event.gameId());
        log.info("Game {}: {} protected by {}", event.gameId(), event.target(), event.playerId());
        completeAbility(event.gameId(), game, event.playerId(), PROTECT);
    }

    private void onIdiotRevealed(CoreEvent.IdiotRevealed event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Idiot revealed in unknown game {}", event.gameId());
            return;
        }
        game.revealIdiot(event.playerId(), clock.instant());
        changed(event.gameId());
        log.info("Game {}: {} is the village idiot, spared by the vote", event.gameId(), event.playerId());
    }

    private void onLonersSpotted(CoreEvent.LonersSpotted event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Loners spotted in unknown game {}", event.gameId());
            return;
        }
        game.spotLoners(event.playerId(), event.places(), clock.instant());
        changed(event.gameId());
        log.info("Game {}: {} spotted loners on {}", event.gameId(), event.playerId(), event.places());
        completeAbility(event.gameId(), game, event.playerId(), SPOT_LONERS);
    }

    private void onPlayersCounted(CoreEvent.PlayersCounted event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Players counted in unknown game {}", event.gameId());
            return;
        }
        game.countPlayers(event.playerId(), event.counts(), clock.instant());
        changed(event.gameId());
        log.info("Game {}: {} counted the players: {}", event.gameId(), event.playerId(), event.counts());
        completeAbility(event.gameId(), game, event.playerId(), COUNT_PLAYERS);
    }

    private void onCorpseAppeared(CoreEvent.CorpseAppeared event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Corpse in unknown game {}", event.gameId());
            return;
        }
        game.addCorpse(event.playerId(), event.place(), clock.instant());
        changed(event.gameId());
        log.info("Game {}: corpse of {} on {}", event.gameId(), event.playerId(), event.place());
    }

    private void onCorpseRemoved(CoreEvent.CorpseRemoved event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Corpse removed in unknown game {}", event.gameId());
            return;
        }
        game.removeCorpse(event.playerId());
        changed(event.gameId());
        log.info("Game {}: corpse of {} removed from {}", event.gameId(), event.playerId(), event.place());
    }

    private void onPlayerRevived(CoreEvent.PlayerRevived event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Player revived in unknown game {}", event.gameId());
            return;
        }
        game.revive(event.reviverId(), event.playerId(), event.place(), clock.instant());
        changed(event.gameId());
        refreshNightSenses(event.gameId());
        log.info("Game {}: {} brought {} back to life on {}", event.gameId(), event.reviverId(), event.playerId(),
                event.place());
        if (event.reviverId() != null) {
            completeAbility(event.gameId(), game, event.reviverId(), RESURRECT);
        }
    }

    // --- Roles of the couples ---

    /** Runs {@code action} on the game of {@code gameId}, then announces the change; logs an unknown game. */
    private void update(String gameId, String what, Consumer<Game> action) {
        Game game = games.get(gameId);
        if (game == null) {
            log.warn("{} in unknown game {}", what, gameId);
            return;
        }
        action.accept(game);
        changed(gameId);
    }

    private void onDeathAbilityAvailable(CoreEvent.DeathAbilityAvailable event) {
        update(event.gameId(), "Death ability", game ->
                game.deathAbilityAvailable(event.playerId(), event.ability(), clock.instant()));
        log.info("Game {}: the dead {} may still use {}", event.gameId(), event.playerId(), event.ability());
    }

    private void onMarksCounted(CoreEvent.MarksCounted event) {
        update(event.gameId(), "Marks counted", game -> game.senseMarks(event.playerId(), event.marks(), clock.instant()));
        log.info("Game {}: {} was marked {} times", event.gameId(), event.playerId(), event.marks());
    }

    private void onBearGrowled(CoreEvent.BearGrowled event) {
        update(event.gameId(), "Bear growl", game ->
                game.bearGrowled(event.playerId(), event.place(), event.werewolves(), clock.instant()));
        log.info("Game {}: the bear of {} counts {} werewolves on {}", event.gameId(), event.playerId(),
                event.werewolves(), event.place());
    }

    private void onCoupleFormed(CoreEvent.CoupleFormed event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Couple formed in unknown game {}", event.gameId());
            return;
        }
        game.coupleFormed(event.couple(), event.playerId(), event.partnerId(), clock.instant());
        log.info("Game {}: {} is in love with {} (couple {})", event.gameId(), event.playerId(), event.partnerId(),
                event.couple());
        if (game.coupleComplete(event.couple())) {
            // Both lovers are told: the PAIR of the cupid is answered.
            PendingEvent pending = takePendingEvent(event.gameId(), candidate ->
                    candidate.type().equals(CoreEvent.USE_ABILITY) && PAIR.equals(candidate.ability()));
            if (pending != null) {
                game.pair(pending.player(), game.loversOf(event.couple()));
            }
            changed(event.gameId());
            if (pending != null) {
                pending.result().complete(game.view());
            }
            return;
        }
        changed(event.gameId());
    }

    private void onCoupleJoined(CoreEvent.CoupleJoined event) {
        update(event.gameId(), "Couple joined", game ->
                game.coupleJoined(event.couple(), event.playerId(), event.lovers(), clock.instant()));
        log.info("Game {}: {} joined couple {}", event.gameId(), event.playerId(), event.couple());
    }

    private void onCoupleLeft(CoreEvent.CoupleLeft event) {
        update(event.gameId(), "Couple left", game ->
                game.coupleLeft(event.couple(), event.playerId(), event.team(), clock.instant()));
        log.info("Game {}: {} left couple {}, back in {}", event.gameId(), event.playerId(), event.couple(),
                event.team());
    }

    private void onCoupleMessage(CoreEvent.CoupleMessage event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Couple message in unknown game {}", event.gameId());
            return;
        }
        game.coupleMessage(event.couple(), event.playerId(), event.text(), clock.instant());
        changed(event.gameId());
        completeEvent(event.gameId(), game, pending -> pending.type().equals(CoreEvent.SEND_COUPLE_MESSAGE)
                && pending.player().equals(event.playerId()));
    }

    private void onRoleGuessed(CoreEvent.RoleGuessed event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Role guessed in unknown game {}", event.gameId());
            return;
        }
        game.guess(event.playerId(), event.target(), event.role());
        changed(event.gameId());
        log.info("Game {}: Kira {} named {} for {}", event.gameId(), event.playerId(), event.role(), event.target());
        completeAbility(event.gameId(), game, event.playerId(), GUESS);
    }

    private void onPreyChosen(CoreEvent.PreyChosen event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Prey chosen in unknown game {}", event.gameId());
            return;
        }
        game.prey(event.playerId(), event.target());
        changed(event.gameId());
        log.info("Game {}: the white werewolf {} will devour {}", event.gameId(), event.playerId(), event.target());
        completeAbility(event.gameId(), game, event.playerId(), DEVOUR);
    }

    private void onInfectionArmed(CoreEvent.InfectionArmed event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Infection armed in unknown game {}", event.gameId());
            return;
        }
        game.armInfection(event.playerId());
        changed(event.gameId());
        log.info("Game {}: the infect father {} armed his infection", event.gameId(), event.playerId());
        completeAbility(event.gameId(), game, event.playerId(), INFECT);
    }

    private void onPlayerInfected(CoreEvent.PlayerInfected event) {
        update(event.gameId(), "Player infected", game -> game.infect(event.playerId(), clock.instant()));
        log.info("Game {}: {} was infected", event.gameId(), event.playerId());
    }

    private void onInfectionAnnounced(CoreEvent.InfectionAnnounced event) {
        update(event.gameId(), "Infection announced", game -> game.announceInfection(clock.instant()));
    }

    private void onPlayerTeleported(CoreEvent.PlayerTeleported event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Player teleported in unknown game {}", event.gameId());
            return;
        }
        game.teleport(event.target(), event.to(), clock.instant());
        changed(event.gameId());
        log.info("Game {}: {} teleported {} from {} to {}", event.gameId(), event.playerId(), event.target(),
                event.from(), event.to());
    }

    /** Follows the teleportation of every player who left the place: only then is the use complete. */
    private void onPlaceScattered(CoreEvent.PlaceScattered event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Place scattered in unknown game {}", event.gameId());
            return;
        }
        game.scatter(event.playerId(), event.place());
        changed(event.gameId());
        refreshNightSenses(event.gameId());
        log.info("Game {}: {} emptied {}", event.gameId(), event.playerId(), event.place());
        completeAbility(event.gameId(), game, event.playerId(), TELEPORT);
    }

    private void onPlacesEnlarged(CoreEvent.PlacesEnlarged event) {
        update(event.gameId(), "Places enlarged", game -> game.enlargePlaces(event.extraCapacity(), clock.instant()));
        log.info("Game {}: every place holds {} more players than at the start", event.gameId(), event.extraCapacity());
    }

    /** Completes the oldest {@code USE_ABILITY} of {@code player} with {@code ability} still waiting. */
    private void completeAbility(String gameId, Game game, String player, String ability) {
        completeEvent(gameId, game, pending -> pending.type().equals(CoreEvent.USE_ABILITY)
                && pending.player().equals(player) && ability.equals(pending.ability()));
    }

    private void onPhaseChanged(CoreEvent.PhaseChanged event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Phase changed in unknown game {}", event.gameId());
            return;
        }
        Phase phase = Phase.of(event.phase());
        if (phase == null) {
            log.warn("Game {}: unknown phase {}", event.gameId(), event.phase());
            return;
        }
        game.changePhase(phase, event.day(), clock.instant());
        changed(event.gameId());
        refreshNightSenses(event.gameId());
        log.info("Game {}: {} {}", event.gameId(), phase, event.day());
    }

    private void onPlayerMoved(CoreEvent.PlayerMoved event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Player moved in unknown game {}", event.gameId());
            return;
        }
        game.move(event.playerId(), event.to(), clock.instant());
        changed(event.gameId());
        refreshNightSenses(event.gameId());
        log.info("Game {}: player {} moved from {} to {}", event.gameId(), event.playerId(), event.from(), event.to());
        completeEvent(event.gameId(), game, pending ->
                pending.type().equals(CoreEvent.MOVE_PLAYER) && pending.player().equals(event.playerId()));
    }

    private void onEventRejected(CoreEvent.EventRejected event) {
        log.info("Game {}: {} rejected by core: {}", event.gameId(), event.eventType(), event.reason());
        if (event.gameId() == null || event.eventType() == null) {
            return;
        }
        PendingEvent pending = takePendingEvent(event.gameId(), candidate -> candidate.type().equals(event.eventType()));
        if (pending != null) {
            pending.result().completeExceptionally(new EventRejectedException(event.reason()));
        }
    }

    private void onGameEnded(CoreEvent.GameEnded event) {
        Game game = games.get(event.gameId());
        if (game == null) {
            log.warn("Unknown game {} ended", event.gameId());
            return;
        }
        Instant now = clock.instant();
        game.end(event.winningTeam(), event.winners(), now);
        changed(event.gameId());
        log.info("Game {} ended: {} win ({})", event.gameId(), event.winningTeam(), event.winners());
        for (Consumer<FinishedGame> listener : endListeners) {
            try {
                listener.accept(game.finished(now));
            } catch (RuntimeException e) {
                log.warn("An end listener failed for game {}", event.gameId(), e);
            }
        }
    }

    /**
     * The games the core does not run any more will never go on. The core registers a game before announcing its
     * creation, and announces its end before removing it: a game missing here has nothing left to tell.
     */
    private void onGameList(CoreEvent.GameList event) {
        if (event.gameIds() == null) {
            return;
        }
        Set<String> known = Set.copyOf(event.gameIds());
        for (Game game : games.values()) {
            if (game.status() == GameStatus.RUNNING && !known.contains(game.id())) {
                log.warn("Game {} is no longer known by the core: interrupted", game.id());
                game.interrupt("the core no longer runs this game", clock.instant());
                changed(game.id());
            }
        }
    }

    /** Forgets the games over for longer than the retention: whoever still follows them is told they are gone. */
    private void forgetOldGames() {
        Instant limit = clock.instant().minus(retention);
        for (Game game : games.values()) {
            if (game.isOverSince(limit)) {
                games.remove(game.id());
                pendingEvents.remove(game.id());
                pendingMarks.remove(game.id());
                changed(game.id());
                log.info("Game {} forgotten: over for more than {}", game.id(), retention);
            }
        }
    }

    private void onCoreShutdown(CoreEvent.CoreShutdown event) {
        log.warn("Core is shutting down ({}); interrupted games: {}", event.reason(), event.interruptedGames());
        String reason = "core shut down: " + event.reason();
        if (event.interruptedGames() != null) {
            for (String gameId : event.interruptedGames()) {
                Game game = games.get(gameId);
                if (game != null) {
                    game.interrupt(reason, clock.instant());
                    changed(gameId);
                }
            }
        }
        failAllPending("core is shutting down");
    }

    private void changed(String gameId) {
        Game game = games.get(gameId);
        if (game != null) {
            game.touch();
        }
        for (Consumer<String> listener : changeListeners) {
            try {
                listener.accept(gameId);
            } catch (RuntimeException e) {
                log.warn("A change listener failed for game {}", gameId, e);
            }
        }
    }

    private void completeEvent(String gameId, Game game, Predicate<PendingEvent> answered) {
        PendingEvent pending = takePendingEvent(gameId, answered);
        if (pending != null) {
            pending.result().complete(game.view());
        }
    }

    /** Removes the event answered by a message: the oldest one that matches. */
    private PendingEvent takePendingEvent(String gameId, Predicate<PendingEvent> answered) {
        Deque<PendingEvent> queue = pendingEvents.get(gameId);
        if (queue == null) {
            return null;
        }
        synchronized (queue) {
            Iterator<PendingEvent> it = queue.iterator();
            while (it.hasNext()) {
                PendingEvent pending = it.next();
                if (answered.test(pending)) {
                    it.remove();
                    return pending;
                }
            }
            return null;
        }
    }

    private void failAllPending(String reason) {
        pendingCreations.values().forEach(pending ->
                pending.result().completeExceptionally(new CoreUnavailableException(reason)));
        pendingEvents.values().forEach(queue -> {
            synchronized (queue) {
                queue.forEach(pending -> pending.result().completeExceptionally(new CoreUnavailableException(reason)));
                // Nobody waits for them to remove them: they would take the answers of later events.
                queue.removeIf(PendingEvent::unattended);
            }
        });
        pendingMarks.values().forEach(queue -> {
            synchronized (queue) {
                queue.forEach(pending -> pending.completeExceptionally(new CoreUnavailableException(reason)));
            }
        });
    }

    private Game find(String gameId) {
        Game game = games.get(gameId);
        if (game == null) {
            throw new GameNotFoundException(gameId);
        }
        return game;
    }

    private <T> T await(CompletableFuture<T> result) {
        try {
            return result.get(responseTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new CoreUnavailableException("The core did not answer within " + responseTimeout.toMillis() + "ms");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CoreUnavailableException("Interrupted while waiting for the core", e);
        }
    }
}
