package com.lgw.core.session;

import com.lgw.core.config.ConfigurationValidator;
import com.lgw.core.config.GameConfiguration;
import com.lgw.core.config.InvalidConfigurationException;
import com.lgw.core.domain.GameId;
import com.lgw.core.game.Game;
import com.lgw.core.game.GameFactory;
import com.lgw.core.game.event.GameEvent;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Entry point of the game engine: creates games, routes events to them and keeps track of the
 * running ones. Thread-safe; any number of games run concurrently, each in its own thread.
 * A finished game removes itself from the manager and its thread ends.
 */
public final class GameManager {

    static final String SHUTTING_DOWN = "core is shutting down";

    private final ConfigurationValidator validator;
    private final GameFactory gameFactory;
    private final GameListener listener;
    private final PhaseScheduler phaseScheduler;
    private final ConcurrentMap<GameId, GameSession> sessions = new ConcurrentHashMap<>();
    private final Object lifecycleLock = new Object();
    private boolean shuttingDown;

    public GameManager(ConfigurationValidator validator, GameFactory gameFactory, GameListener listener,
                       PhaseScheduler phaseScheduler) {
        this.validator = Objects.requireNonNull(validator, "validator");
        this.gameFactory = Objects.requireNonNull(gameFactory, "gameFactory");
        this.listener = Objects.requireNonNull(listener, "listener");
        this.phaseScheduler = Objects.requireNonNull(phaseScheduler, "phaseScheduler");
    }

    /**
     * Validates the configuration, gives a role (hence a team) and a starting place to every player and
     * starts the game thread.
     *
     * @throws InvalidConfigurationException if the configuration is illegal, the game id is in use or
     *                                       the manager is shutting down
     */
    public void createGame(GameConfiguration configuration) throws InvalidConfigurationException {
        validator.validate(configuration);
        Game game = gameFactory.create(configuration);
        GameSession session = new GameSession(game, listener, this::unregister, phaseScheduler);
        synchronized (lifecycleLock) {
            if (shuttingDown) {
                throw new InvalidConfigurationException(SHUTTING_DOWN);
            }
            if (sessions.putIfAbsent(game.id(), session) != null) {
                throw new InvalidConfigurationException("game id already in use: " + game.id());
            }
            session.start();
        }
    }

    /**
     * Hands an event to the referee of a running game. The decision is notified to the listener.
     *
     * @throws UnknownGameException if no running game has this id
     */
    public void submitEvent(GameId gameId, GameEvent event) throws UnknownGameException {
        GameSession session = sessions.get(gameId);
        if (session == null || !session.submit(event)) {
            throw new UnknownGameException(gameId);
        }
    }

    /**
     * Asks a running game for the marks of its werewolves, reported to the listener
     * ({@link GameListener#onMarksReported}) after every event submitted before.
     *
     * @throws UnknownGameException if no running game has this id
     */
    public void requestMarks(GameId gameId) throws UnknownGameException {
        GameSession session = sessions.get(gameId);
        if (session == null || !session.requestMarks()) {
            throw new UnknownGameException(gameId);
        }
    }

    public boolean isRunning(GameId gameId) {
        return sessions.containsKey(gameId);
    }

    /**
     * @return the ids of the running games, sorted. A game is only left out once its end was notified to the listener.
     */
    public List<GameId> runningGames() {
        return sessions.keySet().stream().sorted(Comparator.comparing(GameId::value)).toList();
    }

    public int runningGameCount() {
        return sessions.size();
    }

    /**
     * Stops every running game (without a winner), waits for their threads to exit and refuses any
     * new game from now on. A game whose final event was already queued still ends normally.
     *
     * @return the interrupted games and whether every thread terminated within the timeout
     */
    public ShutdownReport shutdown(Duration timeout) throws InterruptedException {
        List<GameSession> running;
        synchronized (lifecycleLock) {
            shuttingDown = true;
            running = List.copyOf(sessions.values());
        }
        running.forEach(GameSession::stop);
        long deadline = System.nanoTime() + timeout.toNanos();
        boolean allTerminated = true;
        for (GameSession session : running) {
            Duration remaining = Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
            allTerminated &= session.awaitTermination(remaining);
        }
        List<GameId> interrupted = running.stream()
                .filter(session -> !session.hasEnded())
                .map(GameSession::gameId)
                .sorted(Comparator.comparing(GameId::value))
                .toList();
        return new ShutdownReport(interrupted, allTerminated);
    }

    private void unregister(GameSession session) {
        sessions.remove(session.gameId(), session);
    }
}
