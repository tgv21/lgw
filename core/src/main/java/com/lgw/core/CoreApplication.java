package com.lgw.core;

import com.lgw.core.application.BackendNotifier;
import com.lgw.core.application.CommandHandler;
import com.lgw.core.config.ConfigurationValidator;
import com.lgw.core.domain.GameId;
import com.lgw.core.game.GameFactory;
import com.lgw.core.game.RoleAssigner;
import com.lgw.core.map.InvalidMapException;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.SpawnAssigner;
import com.lgw.core.map.loader.MapCatalogLoader;
import com.lgw.core.network.BackendLink;
import com.lgw.core.network.CoreServer;
import com.lgw.core.protocol.CoreShutdownMessage;
import com.lgw.core.protocol.MessageCodec;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.session.ExecutorPhaseScheduler;
import com.lgw.core.session.GameManager;
import com.lgw.core.session.ShutdownReport;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Wires the core components together and runs the socket server.
 *
 * <p>Usage: {@code java -jar lgw-core.jar <port>}
 */
public final class CoreApplication implements AutoCloseable {

    static final int EXIT_OK = 0;
    static final int EXIT_START_FAILURE = 1;
    static final int EXIT_USAGE = 2;

    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(5);

    private final GameManager gameManager;
    private final CoreServer server;
    private final ExecutorPhaseScheduler phaseScheduler = new ExecutorPhaseScheduler();
    private boolean closed;

    /**
     * @param port   port to listen on ({@code 0} for any free port)
     * @param random source of the team and spawn draws
     * @param maps   map sets available to the games
     * @param roles  roles available to the games
     * @param clock  time source of the game rules (movement cooldown)
     */
    public CoreApplication(int port, RandomGenerator random, MapCatalog maps, RoleCatalog roles, InstantSource clock) {
        this(port, random, maps, roles, clock, ConfigurationValidator.MIN_PHASE_DURATION_SECONDS);
    }

    /**
     * Same as the public constructor, with another shortest phase duration (for the tests that need
     * the day/night cycle to run in real time).
     */
    CoreApplication(int port, RandomGenerator random, MapCatalog maps, RoleCatalog roles, InstantSource clock,
                    int minPhaseDurationSeconds) {
        BackendLink link = new BackendLink();
        GameFactory factory = new GameFactory(new RoleAssigner(random), new SpawnAssigner(random), maps, roles, clock,
                random);
        this.gameManager = new GameManager(new ConfigurationValidator(maps, roles, minPhaseDurationSeconds), factory,
                new BackendNotifier(link), phaseScheduler);
        this.server = new CoreServer(port, new MessageCodec(), new CommandHandler(gameManager, maps, roles), link);
    }

    public void start() throws IOException {
        server.start();
    }

    public int port() {
        return server.port();
    }

    public GameManager gameManager() {
        return gameManager;
    }

    /**
     * Blocks until the application is closed (normally by the shutdown hook installed by {@link #main}).
     */
    public void awaitTermination() throws InterruptedException {
        server.awaitTermination();
    }

    /**
     * Stops every running game, then tells the backend that the core is shutting down
     * ({@code CORE_SHUTDOWN}, with the interrupted games) and closes the server.
     *
     * <p>Games are stopped first so that the backend still receives what they emit while stopping,
     * and so that the farewell can list the interrupted games. Idempotent and thread-safe: it may be
     * called both by the shutdown hook and by {@link #main} itself.
     */
    @Override
    public synchronized void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        List<String> interrupted = List.of();
        try {
            ShutdownReport report = gameManager.shutdown(SHUTDOWN_TIMEOUT);
            interrupted = report.interruptedGames().stream().map(GameId::value).toList();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            phaseScheduler.close();
            server.close(new CoreShutdownMessage(CoreServer.SHUTDOWN_REASON, interrupted));
        }
    }

    public static void main(String[] args) {
        int port;
        try {
            port = ServerArguments.parsePort(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(EXIT_USAGE);
            return;
        }
        int exitCode = run(port);
        if (exitCode != EXIT_OK) {
            System.exit(exitCode);
        }
    }

    /**
     * Runs the core until it is closed, then releases everything.
     *
     * <p>In production the process is stopped by a signal: the shutdown hook closes the application,
     * which releases {@link #awaitTermination()} and lets the try-with-resources finish (its second
     * {@code close()} is a no-op). The explicit close keeps the shutdown clean even if the server
     * stops by any other way.
     *
     * @return the process exit code
     */
    static int run(int port) {
        MapCatalog maps;
        try {
            maps = MapCatalogLoader.loadBundled();
        } catch (InvalidMapException e) {
            System.err.println("cannot load the map sets: " + e.getMessage());
            return EXIT_START_FAILURE;
        }
        SecureRandom random = new SecureRandom();
        try (CoreApplication application = new CoreApplication(port, random, maps, RoleCatalog.standard(),
                Clock.systemUTC())) {
            try {
                application.start();
            } catch (IOException e) {
                System.err.println("cannot listen on port " + port + ": " + e.getMessage());
                return EXIT_START_FAILURE;
            }
            Runtime.getRuntime().addShutdownHook(shutdownHook(application));
            application.awaitTermination();
            return EXIT_OK;
        } catch (IOException e) {
            System.err.println("error during shutdown: " + e.getMessage());
            return EXIT_START_FAILURE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return EXIT_START_FAILURE;
        }
    }

    /**
     * The hook run by the JVM on SIGTERM / SIGINT (Ctrl+C): closes the application, which notifies the
     * backend with {@code CORE_SHUTDOWN}. Not run on SIGKILL or a hard kill.
     */
    static Thread shutdownHook(CoreApplication application) {
        return new Thread(() -> closeQuietly(application), "core-shutdown");
    }

    private static void closeQuietly(CoreApplication application) {
        try {
            application.close();
        } catch (IOException e) {
            System.err.println("error during shutdown: " + e.getMessage());
        }
    }
}
