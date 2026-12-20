package com.lgw.backend.game;

import com.lgw.backend.core.CoreCommandSender;
import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.game.GameExceptions.CoreUnavailableException;
import com.lgw.backend.game.GameExceptions.EventRejectedException;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs games through the core.
 *
 * <p>The core is the referee: the backend sends it commands ({@code CREATE_GAME}, {@code KILL_PLAYER}) and
 * keeps a copy of each game, updated from the core's messages only. The protocol is asynchronous, so each
 * operation waits for the matching message:
 * <ul>
 *   <li>a creation waits for {@code GAME_CREATED} / {@code GAME_REJECTED} with its game id;</li>
 *   <li>a kill waits for {@code PLAYER_KILLED} of its target, or the next {@code EVENT_REJECTED} of its game
 *       (the core answers the events of a game in the order it received them).</li>
 * </ul>
 * Messages nobody waits for ({@code GAME_ENDED}, {@code CORE_SHUTDOWN}) update the games as they come.
 */
public class GameService implements CoreEventListener {

    private static final Logger log = LoggerFactory.getLogger(GameService.class);

    private record PendingCreation(List<String> players, String createdBy, CompletableFuture<GameView> result) {
    }

    private record PendingKill(String target, CompletableFuture<GameView> result) {
    }

    private final CoreCommandSender sender;
    private final Duration responseTimeout;
    private final Clock clock;
    private final Supplier<String> idGenerator;

    private final Map<String, Game> games = new ConcurrentHashMap<>();
    private final Map<String, PendingCreation> pendingCreations = new ConcurrentHashMap<>();
    /** Kills sent and not answered yet, per game, in sending order. Each deque is guarded by itself. */
    private final Map<String, Deque<PendingKill>> pendingKills = new ConcurrentHashMap<>();

    public GameService(CoreCommandSender sender, Duration responseTimeout) {
        this(sender, responseTimeout, Clock.systemUTC(), () -> UUID.randomUUID().toString());
    }

    GameService(CoreCommandSender sender, Duration responseTimeout, Clock clock, Supplier<String> idGenerator) {
        this.sender = sender;
        this.responseTimeout = responseTimeout;
        this.clock = clock;
        this.idGenerator = idGenerator;
    }

    /**
     * Sends a game configuration to the core, which validates it and starts the game.
     *
     * @param players   unique ids of the players
     * @param teams     number of players per team name, e.g. {@code {"VILLAGER": 3, "WEREWOLF": 2}}
     * @param createdBy id of the player creating the game, may be {@code null}
     * @return the running game, with the team the core gave to each player
     * @throws GameRejectedException    if the core refused the configuration
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView createGame(List<String> players, Map<String, Integer> teams, String createdBy) {
        String gameId = idGenerator.get();
        CompletableFuture<GameView> result = new CompletableFuture<>();
        pendingCreations.put(gameId, new PendingCreation(List.copyOf(players), createdBy, result));
        try {
            sender.send(new CoreCommand.CreateGame(gameId, players, teams));
            log.info("Game {} sent to core: {} players, teams {}", gameId, players.size(), teams);
            return await(result);
        } catch (IOException e) {
            throw new CoreUnavailableException("Cannot reach the core: " + e.getMessage(), e);
        } finally {
            pendingCreations.remove(gameId);
        }
    }

    /**
     * Asks the core to kill a player.
     *
     * @return the game once the core accepted the kill. If the kill ends the game, the end
     *         ({@code GAME_ENDED}) follows right after and may not be in this view yet.
     * @throws GameNotFoundException    if the game is unknown
     * @throws EventRejectedException   if the game is over, or the core refused the kill (unknown or dead target…)
     * @throws CoreUnavailableException if the core cannot be reached or does not answer in time
     */
    public GameView killPlayer(String gameId, String target) {
        Game game = find(gameId);
        if (game.status() != GameStatus.RUNNING) {
            throw new EventRejectedException("game is over");
        }
        PendingKill pending = new PendingKill(target, new CompletableFuture<>());
        Deque<PendingKill> queue = pendingKills.computeIfAbsent(gameId, id -> new ArrayDeque<>());
        try {
            // Queue and send together, so the queue order is the order the core receives the kills.
            synchronized (queue) {
                queue.addLast(pending);
                sender.send(new CoreCommand.KillPlayer(gameId, target));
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

    public GameView getGame(String gameId) {
        return find(gameId).view();
    }

    /** Every game known by the backend, most recent first. */
    public List<GameView> listGames() {
        return games.values().stream()
                .map(Game::view)
                .sorted(Comparator.comparing(GameView::createdAt).reversed())
                .toList();
    }

    // --- Messages from the core (reader thread) ---

    @Override
    public void onEvent(CoreEvent event) {
        switch (event) {
            case CoreEvent.GameCreated created -> onGameCreated(created);
            case CoreEvent.GameRejected rejected -> onGameRejected(rejected);
            case CoreEvent.PlayerKilled killed -> onPlayerKilled(killed);
            case CoreEvent.EventRejected rejected -> onEventRejected(rejected);
            case CoreEvent.GameEnded ended -> onGameEnded(ended);
            case CoreEvent.Error error -> log.warn("Core reported an error: {}", error.reason());
            case CoreEvent.CoreShutdown shutdown -> onCoreShutdown(shutdown);
        }
    }

    @Override
    public void onCoreDisconnected(String reason) {
        failAllPending("connection to core lost (" + reason + ")");
    }

    private void onGameCreated(CoreEvent.GameCreated event) {
        PendingCreation pending = pendingCreations.get(event.gameId());
        Game game = new Game(event.gameId(),
                pending == null ? null : pending.createdBy(),
                clock.instant(),
                pending == null ? null : pending.players(),
                event.assignments() == null ? Map.of() : event.assignments());
        games.put(game.id(), game);
        log.info("Game {} started: {}", event.gameId(), event.assignments());
        if (pending != null) {
            pending.result().complete(game.view());
        }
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
        game.kill(event.playerId());
        log.info("Game {}: player {} killed", event.gameId(), event.playerId());
        PendingKill pending = takePendingKill(event.gameId(), event.playerId());
        if (pending != null) {
            pending.result().complete(game.view());
        }
    }

    private void onEventRejected(CoreEvent.EventRejected event) {
        log.info("Game {}: {} rejected by core: {}", event.gameId(), event.eventType(), event.reason());
        if (event.gameId() == null || !CoreEvent.KILL_PLAYER.equals(event.eventType())) {
            return;
        }
        PendingKill pending = takePendingKill(event.gameId(), null);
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
        game.end(event.winningTeam(), event.winners());
        log.info("Game {} ended: {} win ({})", event.gameId(), event.winningTeam(), event.winners());
    }

    private void onCoreShutdown(CoreEvent.CoreShutdown event) {
        log.warn("Core is shutting down ({}); interrupted games: {}", event.reason(), event.interruptedGames());
        String reason = "core shut down: " + event.reason();
        if (event.interruptedGames() != null) {
            for (String gameId : event.interruptedGames()) {
                Game game = games.get(gameId);
                if (game != null) {
                    game.interrupt(reason);
                }
            }
        }
        failAllPending("core is shutting down");
    }

    /**
     * Removes the kill answered by a message: the one of {@code target} if given, else the oldest.
     */
    private PendingKill takePendingKill(String gameId, String target) {
        Deque<PendingKill> queue = pendingKills.get(gameId);
        if (queue == null) {
            return null;
        }
        synchronized (queue) {
            if (target == null) {
                return queue.pollFirst();
            }
            Iterator<PendingKill> it = queue.iterator();
            while (it.hasNext()) {
                PendingKill pending = it.next();
                if (pending.target().equals(target)) {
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
        pendingKills.values().forEach(queue -> {
            synchronized (queue) {
                queue.forEach(pending -> pending.result().completeExceptionally(new CoreUnavailableException(reason)));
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

    private GameView await(CompletableFuture<GameView> result) {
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
