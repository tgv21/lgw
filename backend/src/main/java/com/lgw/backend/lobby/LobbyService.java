package com.lgw.backend.lobby;

import com.lgw.backend.auth.DiscordUser;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.NotAllowedException;
import com.lgw.backend.game.GameService;
import com.lgw.backend.game.GameStatus;
import com.lgw.backend.game.GameView;
import com.lgw.backend.game.MoveCooldown;
import com.lgw.backend.game.PlayerProfile;
import com.lgw.backend.lobby.LobbyExceptions.LobbyConflictException;
import com.lgw.backend.lobby.LobbyExceptions.LobbyNotFoundException;
import com.lgw.backend.lobby.LobbyExceptions.NotHostException;
import com.lgw.backend.map.GameMap;
import com.lgw.backend.map.MapService;
import com.lgw.backend.role.GameRole;
import com.lgw.backend.role.RoleService;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lobbies: where players gather before a game (in memory for now).
 *
 * <p>A player creates a lobby and becomes its host; others join and leave. The host chooses the map, the
 * roles (by default, one werewolf per 4 players, at least one; or only the size of each team, the roles being then
 * drawn at the start in secret, see {@link RoleDraw}; or nothing, a balanced composition being then drawn at the start,
 * see {@link BalancedDraw}) and the duration of a day and of a night, and
 * starts the game once the lobby is ready: {@link #problems} lists what is wrong (number of players not
 * supported by the map, unknown role, roles not matching the number of players…). The core still has the last
 * word: it may reject the configuration (→ 422).
 *
 * <p>A lobby always has its host in it: when the host leaves, another member takes over, and the host may hand the
 * lobby over at any time ({@link #transferHost}). A member leaves explicitly ({@link #leave}) or by no longer having
 * the lobby open ({@link #connect}); the last member leaving deletes the lobby.
 *
 * <p>Once a game is over, its players may gather again with the same settings ({@link #rematch}).
 *
 * <p>Every change of a lobby (creation, members, settings, start, end of its game, deletion) is announced to the change
 * listeners ({@link #addChangeListener}), e.g. to push it to the members.
 */
public class LobbyService implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(LobbyService.class);

    static final String VILLAGER = "villager";
    static final String WEREWOLF = "werewolf";
    /** The seer, who becomes a {@link #CHATTY_SEER} when the host wants it: never both in the same game. */
    static final String SEER = "seer";
    static final String CHATTY_SEER = "chatty_seer";

    /** Fewest players of a game with a random couple ({@code MIN_PLAYERS_WITH_A_COUPLE} of the core). */
    private static final int MIN_PLAYERS_WITH_A_COUPLE = 3;

    private final GameService games;
    private final MapService maps;
    private final RoleService roles;
    private final int defaultPhaseDurationSeconds;
    private final int defaultMoveCooldownSeconds;
    private final Clock clock;
    private final Supplier<String> idGenerator;
    private final Map<String, Lobby> lobbies = new ConcurrentHashMap<>();
    /** For each game started from a lobby, what it takes to play again; forgotten with the game. */
    private final Map<String, Rematch> rematches = new ConcurrentHashMap<>();
    private final List<Consumer<String>> changeListeners = new CopyOnWriteArrayList<>();
    private final RoleDraw roleDraw = new RoleDraw(new SecureRandom());
    private final BalancedDraw balancedDraw;
    private final Duration absenceGrace;
    private final Delays delays;
    /** Runs the {@link #delays} when they are not given (tests give their own); {@code null} otherwise. */
    private final ScheduledExecutorService departureTimer;

    /** What a game leaves for the next one. Guarded by itself. */
    private static final class Rematch {

        final Lobby.Settings settings;
        final Set<String> players;
        /** The lobby where the players gather again; {@code null} until one of them asks for it. */
        String lobbyId;

        Rematch(Lobby.Settings settings, List<String> players) {
            this.settings = settings;
            this.players = Set.copyOf(players);
        }
    }

    /** Runs a task later. */
    @FunctionalInterface
    interface Delays {

        /** @return cancels the task, if it did not run yet */
        Runnable schedule(Duration delay, Runnable task);
    }

    /**
     * @param defaultPhaseDurationSeconds duration of a day and of a night when the host did not choose one
     * @param defaultMoveCooldownSeconds  minimum time between two moves of a player when the host did not choose one
     * @param absenceGrace                how long a member may have no open stream on the lobby (closed tab, page
     *                                    reloaded, network down) before leaving it
     * @param composition                 how the balanced compositions are drawn
     */
    public LobbyService(GameService games, MapService maps, RoleService roles, int defaultPhaseDurationSeconds,
                        int defaultMoveCooldownSeconds, Duration absenceGrace, CompositionProperties composition) {
        this(games, maps, roles, defaultPhaseDurationSeconds, defaultMoveCooldownSeconds, absenceGrace,
                () -> UUID.randomUUID().toString(), composition);
    }

    /** @param idGenerator ids of the new lobbies (see {@link com.lgw.backend.deploy.VersionedIds}) */
    public LobbyService(GameService games, MapService maps, RoleService roles, int defaultPhaseDurationSeconds,
                        int defaultMoveCooldownSeconds, Duration absenceGrace, Supplier<String> idGenerator,
                        CompositionProperties composition) {
        this(games, maps, roles, defaultPhaseDurationSeconds, defaultMoveCooldownSeconds, Clock.systemUTC(),
                idGenerator, absenceGrace, null, composition);
    }

    /** @param delays runs the departures of the absent members; {@code null}: a timer thread of the service */
    LobbyService(GameService games, MapService maps, RoleService roles, int defaultPhaseDurationSeconds,
                 int defaultMoveCooldownSeconds, Clock clock, Supplier<String> idGenerator, Duration absenceGrace, Delays delays,
                 CompositionProperties composition) {
        this.games = games;
        this.maps = maps;
        this.roles = roles;
        this.defaultPhaseDurationSeconds = defaultPhaseDurationSeconds;
        this.defaultMoveCooldownSeconds = defaultMoveCooldownSeconds;
        this.clock = clock;
        this.idGenerator = idGenerator;
        this.absenceGrace = absenceGrace;
        this.balancedDraw = new BalancedDraw(composition, new SecureRandom());
        if (delays == null) {
            ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(
                    Thread.ofPlatform().name("lobby-departures").daemon().factory());
            this.departureTimer = timer;
            this.delays = (delay, task) -> {
                ScheduledFuture<?> future = timer.schedule(task, delay.toMillis(), TimeUnit.MILLISECONDS);
                return () -> future.cancel(false);
            };
        } else {
            this.departureTimer = null;
            this.delays = delays;
        }
        // A lobby closes when its game is over.
        games.addChangeListener(this::onGameChanged);
    }

    @Override
    public void close() {
        if (departureTimer != null) {
            departureTimer.shutdownNow();
        }
    }

    /** {@code listener} receives the id of each lobby that changed, or was deleted. It must return quickly. */
    public void addChangeListener(Consumer<String> listener) {
        changeListeners.add(listener);
    }

    /**
     * Creates a lobby hosted by {@code user}, who joins it: they leave the games they are still playing (see
     * {@link #join}).
     *
     * @throws com.lgw.backend.game.GameExceptions.InvalidSettingException if the move cooldown is out of bounds
     */
    public LobbyView create(DiscordUser user, Lobby.Settings settings) {
        moveCooldown(settings.moveCooldownSeconds(), settings.phaseDurationSeconds());
        Lobby lobby = open(user, settings);
        games.leaveRunningGames(user.id());
        return view(lobby);
    }

    private Lobby open(DiscordUser user, Lobby.Settings settings) {
        Lobby lobby = new Lobby(idGenerator.get(), clock.instant(), member(user), settings);
        lobbies.put(lobby.id, lobby);
        log.info("Lobby {} created by {} on map {}", lobby.id, user.id(), settings.map());
        changed(lobby.id);
        return lobby;
    }

    /**
     * {@code user} wants to play again with the players of a game that is over. The first one creates a lobby with the
     * settings of the last game and becomes its host; the others join it. Nobody is brought there without asking: a
     * player who left would prevent the start. If everybody left that lobby, or its game is over too, the next one
     * creates another.
     *
     * @throws GameNotFoundException  if the game is unknown
     * @throws NotAllowedException    if they did not play it
     * @throws LobbyConflictException if the game still runs or did not start from a lobby, if they are still alive in
     *                                another game (they would abandon it), or if the new game started without them
     */
    public LobbyView rematch(String gameId, DiscordUser user) {
        GameStatus status = games.getGame(gameId).status();
        Rematch rematch = rematches.get(gameId);
        if (rematch == null) {
            throw new LobbyConflictException("this game was not started from a lobby");
        }
        if (!rematch.players.contains(user.id())) {
            throw new NotAllowedException("you are not a player of this game");
        }
        if (status == GameStatus.RUNNING) {
            throw new LobbyConflictException("the game is not over");
        }
        if (isAliveInAGame(user.id())) {
            throw new LobbyConflictException("you are still alive in another game");
        }
        String lobbyId;
        synchronized (rematch) {
            Lobby lobby = rematch.lobbyId == null ? null : lobbies.get(rematch.lobbyId);
            if (lobby == null || view(lobby).status() == LobbyStatus.CLOSED) {
                lobby = open(user, rematch.settings);
                rematch.lobbyId = lobby.id;
                return view(lobby);
            }
            lobbyId = lobby.id;
        }
        return join(lobbyId, user);
    }

    private boolean isAliveInAGame(String playerId) {
        return games.listGames().stream()
                .filter(game -> game.status() == GameStatus.RUNNING)
                .flatMap(game -> game.players().stream())
                .anyMatch(player -> player.alive() && player.id().equals(playerId));
    }

    /**
     * The open lobbies (waiting for players, or with a game running), most recent first. The lobbies whose
     * game is over are closed and forgotten.
     */
    public List<LobbyView> list() {
        List<LobbyView> views = lobbies.values().stream().map(this::view).toList();
        views.stream()
                .filter(view -> view.status() == LobbyStatus.CLOSED)
                .forEach(view -> lobbies.remove(view.id()));
        return views.stream()
                .filter(view -> view.status() != LobbyStatus.CLOSED)
                .sorted(Comparator.comparing(LobbyView::createdAt).reversed())
                .toList();
    }

    /**
     * The lobbies whose members still gather (waiting for players, or starting), most recent first. Unlike
     * {@link #list}, forgets nothing.
     */
    public List<LobbyView> gathering() {
        return lobbies.values().stream()
                .map(this::view)
                .filter(view -> view.status() == LobbyStatus.WAITING || view.status() == LobbyStatus.STARTING)
                .sorted(Comparator.comparing(LobbyView::createdAt).reversed())
                .toList();
    }

    public LobbyView get(String lobbyId) {
        return view(find(lobbyId));
    }

    /**
     * {@code user} joins the lobby; nothing changes if already in it. Joining another lobby abandons the games the
     * player is still alive in: they die there, and their role is announced ({@link GameService#leaveRunningGames}).
     * Until then, a player who left a game page may come back to it.
     */
    public LobbyView join(String lobbyId, DiscordUser user) {
        Lobby lobby = find(lobbyId);
        boolean joined = false;
        synchronized (lobby) {
            if (!lobby.members.containsKey(user.id())) {
                requireWaiting(lobby);
                lobby.members.put(user.id(), member(user));
                log.info("Lobby {}: {} joined", lobbyId, user.id());
                changed(lobbyId);
                joined = true;
            }
        }
        // Outside the lock: the core answers the kills.
        if (joined) {
            games.leaveRunningGames(user.id());
        }
        return view(lobby);
    }

    /**
     * {@code user} leaves the lobby. If the host leaves, another member becomes the host (the first one, in order
     * of arrival, who has the lobby open, else the first one); the last member leaving deletes the lobby.
     *
     * @return the lobby, or empty if it was deleted
     */
    public Optional<LobbyView> leave(String lobbyId, DiscordUser user) {
        Lobby lobby = find(lobbyId);
        synchronized (lobby) {
            if (!lobby.members.containsKey(user.id())) {
                return Optional.of(view(lobby));
            }
            requireWaiting(lobby);
            log.info("Lobby {}: {} left", lobbyId, user.id());
            return removeMember(lobby, user.id());
        }
    }

    /**
     * The host hands the lobby over to another member, who then chooses the settings and starts the game.
     *
     * @throws NotHostException        if {@code user} is not the host
     * @throws LobbyConflictException  if {@code newHostId} is not a member, or the game has started
     */
    public LobbyView transferHost(String lobbyId, DiscordUser user, String newHostId) {
        Lobby lobby = find(lobbyId);
        synchronized (lobby) {
            requireHost(lobby, user);
            requireWaiting(lobby);
            if (!lobby.members.containsKey(newHostId)) {
                throw new LobbyConflictException(newHostId + " is not in the lobby");
            }
            if (!newHostId.equals(lobby.hostId)) {
                lobby.hostId = newHostId;
                log.info("Lobby {}: {} handed the lobby over to {}", lobbyId, user.id(), newHostId);
                changed(lobbyId);
            }
            return view(lobby);
        }
    }

    /**
     * A browser of {@code playerId} follows the lobby (its event stream opened): a member who is followed is
     * present. When the last stream of a member closes, they leave the lobby after the absence grace, unless they
     * come back in between (page reloaded, network back). Members who never opened a stream (API clients) stay.
     *
     * @return to call once, when this stream closes
     */
    public Runnable connect(String lobbyId, String playerId) {
        Lobby lobby = lobbies.get(lobbyId);
        if (lobby == null || playerId == null) {
            return () -> {
            };
        }
        synchronized (lobby) {
            lobby.streams.merge(playerId, 1, Integer::sum);
            Runnable departure = lobby.departures.remove(playerId);
            if (departure != null) {
                departure.run();
                log.debug("Lobby {}: {} is back", lobbyId, playerId);
            }
        }
        AtomicBoolean closed = new AtomicBoolean();
        return () -> {
            if (closed.compareAndSet(false, true)) {
                disconnect(lobby, playerId);
            }
        };
    }

    private void disconnect(Lobby lobby, String playerId) {
        synchronized (lobby) {
            if (lobby.streams.computeIfPresent(playerId, (id, count) -> count > 1 ? count - 1 : null) != null) {
                return; // another tab still has the lobby open
            }
            if (lobby.status != LobbyStatus.WAITING || !lobby.members.containsKey(playerId)
                    || lobbies.get(lobby.id) != lobby) {
                return;
            }
            Runnable previous = lobby.departures.put(playerId,
                    delays.schedule(absenceGrace, () -> leaveIfAbsent(lobby, playerId)));
            if (previous != null) {
                previous.run();
            }
        }
    }

    private void leaveIfAbsent(Lobby lobby, String playerId) {
        synchronized (lobby) {
            lobby.departures.remove(playerId);
            if (lobby.isConnected(playerId) || lobby.status != LobbyStatus.WAITING
                    || !lobby.members.containsKey(playerId) || lobbies.get(lobby.id) != lobby) {
                return;
            }
            log.info("Lobby {}: {} left (no longer connected for {} s)", lobby.id, playerId,
                    absenceGrace.toSeconds());
            removeMember(lobby, playerId);
        }
    }

    /** Removes a member (the caller holds the lock); see {@link #leave}. */
    private Optional<LobbyView> removeMember(Lobby lobby, String playerId) {
        lobby.members.remove(playerId);
        Runnable departure = lobby.departures.remove(playerId);
        if (departure != null) {
            departure.run();
        }
        if (lobby.members.isEmpty()) {
            lobbies.remove(lobby.id);
            log.info("Lobby {} deleted: nobody left", lobby.id);
            changed(lobby.id);
            return Optional.empty();
        }
        if (lobby.hostId.equals(playerId)) {
            lobby.hostId = lobby.members.keySet().stream()
                    .filter(lobby::isConnected)
                    .findFirst()
                    .orElseGet(() -> lobby.members.keySet().iterator().next());
            log.info("Lobby {}: {} is the new host", lobby.id, lobby.hostId);
        }
        changed(lobby.id);
        return Optional.of(view(lobby));
    }

    /**
     * The host changes the map, the roles, the phase duration and the move cooldown.
     *
     * @throws com.lgw.backend.game.GameExceptions.InvalidSettingException if the move cooldown is out of bounds; the
     *                                                                     settings are left unchanged
     */
    public LobbyView updateSettings(String lobbyId, DiscordUser user, Lobby.Settings settings) {
        Lobby lobby = find(lobbyId);
        synchronized (lobby) {
            requireHost(lobby, user);
            requireWaiting(lobby);
            moveCooldown(settings.moveCooldownSeconds(), settings.phaseDurationSeconds());
            lobby.apply(settings);
            changed(lobbyId);
            return view(lobby);
        }
    }

    /**
     * The host starts the game: the configuration goes to the core, which gives the roles and the places.
     *
     * @throws LobbyConflictException if the lobby is not ready (see {@link LobbyView#problems()}) or already started
     * @throws com.lgw.backend.game.GameExceptions.GameRejectedException if the core rejected the configuration
     * @throws com.lgw.backend.core.CoreUnavailableException             if the core cannot be reached
     */
    public LobbyView start(String lobbyId, DiscordUser user) {
        Lobby lobby = find(lobbyId);
        String map;
        List<String> players;
        Map<String, Integer> composition;
        int phaseDuration;
        int moveCooldown;
        boolean compositionVisible;
        boolean teamsVisible;
        boolean randomCouple;
        Map<String, PlayerProfile> profiles;
        synchronized (lobby) {
            requireHost(lobby, user);
            requireWaiting(lobby);
            List<String> problems = problems(lobby);
            if (!problems.isEmpty()) {
                throw new LobbyConflictException("the lobby is not ready: " + String.join("; ", problems));
            }
            // STARTING: nobody joins, leaves or changes the settings while the core answers.
            lobby.status = LobbyStatus.STARTING;
            changed(lobbyId);
            map = lobby.map;
            players = lobby.memberIds();
            // The core wants strictly positive counts: the roles nobody plays are left out.
            composition = new LinkedHashMap<>();
            Map<String, Integer> chosen;
            if (lobby.balancedRoles) {
                balancedDraw.warnAboutWeights(roles.listRoles());
                chosen = balancedDraw.draw(players.size(), drawableRoles(lobby));
            } else if (lobby.randomTeams != null) {
                chosen = roleDraw.draw(lobby.randomTeams, drawableRoles(lobby));
            } else {
                chosen = effectiveRoles(lobby);
            }
            chosen.forEach((role, count) -> {
                if (count > 0) {
                    composition.put(lobby.chattySeer && role.equals(SEER) ? CHATTY_SEER : role, count);
                }
            });
            phaseDuration = phaseDuration(lobby.phaseDurationSeconds);
            moveCooldown = moveCooldown(lobby.moveCooldownSeconds, lobby.phaseDurationSeconds);
            compositionVisible = lobby.compositionVisible && lobby.randomTeams == null;
            teamsVisible = lobby.teamsVisible || lobby.randomTeams != null;
            randomCouple = lobby.randomCouple;
            profiles = lobby.members.values().stream()
                    .collect(Collectors.toMap(LobbyView.Member::id, m -> new PlayerProfile(m.name(), m.avatarUrl())));
        }
        try {
            GameView game = games.createGame(map, players, composition, phaseDuration, moveCooldown, user.id(),
                    profiles, compositionVisible, teamsVisible, randomCouple);
            synchronized (lobby) {
                lobby.status = LobbyStatus.STARTED;
                lobby.gameId = game.id();
                rematches.put(game.id(), new Rematch(lobby.settings(), players));
                log.info("Lobby {}: game {} started", lobbyId, game.id());
                changed(lobbyId);
                return view(lobby);
            }
        } catch (RuntimeException e) {
            synchronized (lobby) {
                lobby.status = LobbyStatus.WAITING;
            }
            changed(lobbyId);
            throw e;
        }
    }

    /**
     * The default composition: one werewolf per 4 players (at least one), the others villagers.
     */
    static Map<String, Integer> defaultRoles(int players) {
        int werewolves = Math.max(1, players / 4);
        Map<String, Integer> roles = new LinkedHashMap<>();
        roles.put(VILLAGER, players - werewolves);
        roles.put(WEREWOLF, werewolves);
        return roles;
    }

    /**
     * The roles to draw from: every role of the core, but those forming couples when one is already drawn, and only one
     * of the two seers, the one the host wants.
     */
    private List<GameRole> drawableRoles(Lobby lobby) {
        String otherSeer = lobby.chattySeer ? SEER : CHATTY_SEER;
        return roles.listRoles().stream()
                .filter(role -> !lobby.randomCouple || !role.has(GameService.PAIR))
                .filter(role -> !role.name().equals(otherSeer))
                .toList();
    }

    private List<String> problems(Lobby lobby) {
        List<String> problems = new ArrayList<>();
        int players = lobby.members.size();
        Optional<GameMap> map = maps.findStored(lobby.map);
        if (map.isEmpty()) {
            problems.add(maps.isLoaded()
                    ? "unknown map " + lobby.map
                    : "the map sets are not loaded yet (is the core up?)");
        } else if (!map.get().playerCounts().contains(players)) {
            problems.add("the map " + lobby.map + " is for " + counts(map.get().playerCounts())
                    + " players, there " + (players == 1 ? "is 1 player" : "are " + players + " players"));
        }
        if (lobby.randomCouple && players < MIN_PLAYERS_WITH_A_COUPLE) {
            problems.add("a random couple needs at least " + MIN_PLAYERS_WITH_A_COUPLE + " players");
        }
        if (lobby.balancedRoles) {
            if (!roles.isLoaded()) {
                problems.add("the roles are not loaded yet (is the core up?)");
            } else if (!balancedDraw.isPossible(drawableRoles(lobby))) {
                problems.add("composition.yml gives no weight to any villager, or to any werewolf");
            } else if (players < 2) {
                problems.add("the roles must make at least 2 teams");
            }
            return problems;
        }
        boolean drawn = lobby.randomTeams != null;
        Map<String, Integer> composition = drawn ? lobby.randomTeams : effectiveRoles(lobby);
        if (composition.values().stream().anyMatch(count -> count == null || count < 0)) {
            problems.add("a " + (drawn ? "team" : "role") + " cannot have a negative number of players");
            return problems;
        }
        int total = composition.values().stream().mapToInt(Integer::intValue).sum();
        if (total != players) {
            problems.add("the " + (drawn ? "teams" : "roles") + " account for " + total + " players, there " + (players == 1 ? "is 1" : "are " + players));
        }
        if (!roles.isLoaded()) {
            problems.add("the roles are not loaded yet (is the core up?)");
            return problems;
        }
        // Sides, as the core counts them: the base teams, every player of a SOLO role being a side of their own.
        Set<String> teams = new HashSet<>();
        int soloPlayers = 0;
        for (Map.Entry<String, Integer> entry : composition.entrySet()) {
            // To draw, any role of the team tells its side.
            Optional<GameRole> role = drawn
                    ? drawableRoles(lobby).stream().filter(r -> r.baseTeam().equals(entry.getKey())).findFirst()
                    : roles.findStored(entry.getKey());
            if (role.isEmpty()) {
                problems.add("unknown " + (drawn ? "team " : "role ") + entry.getKey());
            } else if (entry.getValue() > 0 && role.get().solo()) {
                soloPlayers += entry.getValue();
            } else if (entry.getValue() > 0) {
                teams.add(role.get().baseTeam());
            }
            if (!drawn && lobby.randomCouple && entry.getValue() > 0
                    && role.filter(r -> r.has(GameService.PAIR)).isPresent()) {
                problems.add("a random couple cannot be drawn with the role " + entry.getKey());
            }
        }
        if (teams.size() + soloPlayers < 2) {
            problems.add("the roles must make at least 2 teams");
        }
        return problems;
    }

    private static String counts(List<Integer> counts) {
        if (counts.isEmpty()) {
            return "no number of";
        }
        boolean range = counts.getLast() - counts.getFirst() == counts.size() - 1;
        if (range && counts.size() > 1) {
            return counts.getFirst() + " to " + counts.getLast();
        }
        return counts.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    private static Map<String, Integer> effectiveRoles(Lobby lobby) {
        return lobby.roles != null ? lobby.roles : defaultRoles(lobby.members.size());
    }

    /** @param chosen {@code null}: the default one */
    private int phaseDuration(Integer chosen) {
        return chosen != null ? chosen : defaultPhaseDurationSeconds;
    }

    /**
     * @param chosen      {@code null}: the default one
     * @param chosenPhase phase duration chosen with it, or {@code null}: the default one
     */
    private int moveCooldown(Integer chosen, Integer chosenPhase) {
        return MoveCooldown.resolve(chosen, defaultMoveCooldownSeconds, phaseDuration(chosenPhase));
    }

    private LobbyView view(Lobby lobby) {
        synchronized (lobby) {
            closeIfGameOver(lobby);
            boolean drawn = lobby.randomTeams != null;
            boolean teamsVisible = drawn || lobby.teamsVisible;
            // Not drawn before the start: neither the roles nor the size of the teams are known.
            boolean balanced = lobby.balancedRoles;
            return new LobbyView(lobby.id, lobby.status, lobby.hostId, lobby.map,
                    drawn || balanced ? null : Collections.unmodifiableMap(new LinkedHashMap<>(effectiveRoles(lobby))),
                    !drawn && lobby.roles != null,
                    phaseDuration(lobby.phaseDurationSeconds),
                    moveCooldown(lobby.moveCooldownSeconds, lobby.phaseDurationSeconds),
                    !drawn && lobby.compositionVisible,
                    List.copyOf(lobby.members.values()),
                    lobby.status == LobbyStatus.WAITING ? List.copyOf(problems(lobby)) : List.of(),
                    lobby.gameId, lobby.createdAt, null, teamsVisible,
                    drawn ? Collections.unmodifiableMap(new TreeMap<>(lobby.randomTeams))
                            : teamsVisible && !balanced ? teams(effectiveRoles(lobby)) : null,
                    drawn, balanced, lobby.randomCouple, lobby.chattySeer);
        }
    }

    /** Number of players of each team in a composition, by the base team of the roles (the unknown ones left out). */
    private Map<String, Integer> teams(Map<String, Integer> composition) {
        Map<String, Integer> teams = new TreeMap<>();
        composition.forEach((name, count) -> {
            if (count != null && count > 0) {
                roles.findStored(name).ifPresent(role -> teams.merge(role.baseTeam(), count, Integer::sum));
            }
        });
        return Collections.unmodifiableMap(teams);
    }

    private void onGameChanged(String gameId) {
        if (games.findGame(gameId).isEmpty()) {
            rematches.remove(gameId);
        }
        lobbies.values().stream()
                .filter(lobby -> gameId.equals(lobby.gameId))
                .forEach(lobby -> changed(lobby.id));
    }

    private void changed(String lobbyId) {
        for (Consumer<String> listener : changeListeners) {
            try {
                listener.accept(lobbyId);
            } catch (RuntimeException e) {
                log.warn("A change listener failed for lobby {}", lobbyId, e);
            }
        }
    }

    private static void requireHost(Lobby lobby, DiscordUser user) {
        if (!lobby.hostId.equals(user.id())) {
            throw new NotHostException();
        }
    }

    private static void requireWaiting(Lobby lobby) {
        switch (lobby.status) {
            case WAITING -> {
            }
            case STARTING -> throw new LobbyConflictException("the game is starting");
            case STARTED -> throw new LobbyConflictException("the game has already started");
            case CLOSED -> throw new LobbyConflictException("the game is over");
        }
    }

    /** A started lobby closes once its game is over: ended, interrupted, or no longer known. */
    private void closeIfGameOver(Lobby lobby) {
        if (lobby.status != LobbyStatus.STARTED || lobby.gameId == null) {
            return;
        }
        boolean over;
        try {
            over = games.getGame(lobby.gameId).status() != GameStatus.RUNNING;
        } catch (GameNotFoundException e) {
            over = true;
        }
        if (over) {
            lobby.status = LobbyStatus.CLOSED;
            log.info("Lobby {} closed: game {} is over", lobby.id, lobby.gameId);
        }
    }

    private Lobby find(String lobbyId) {
        Lobby lobby = lobbies.get(lobbyId);
        if (lobby == null) {
            throw new LobbyNotFoundException(lobbyId);
        }
        return lobby;
    }

    private static LobbyView.Member member(DiscordUser user) {
        return new LobbyView.Member(user.id(), user.displayName(), user.avatarUrl());
    }
}
