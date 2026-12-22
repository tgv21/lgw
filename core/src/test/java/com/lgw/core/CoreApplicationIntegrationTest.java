package com.lgw.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.lgw.core.testsupport.Await;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestMaps;
import com.lgw.core.testsupport.TestBackendClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end: the fully wired application, driven over its socket like the real backend.
 */
class CoreApplicationIntegrationTest {

    @TempDir
    Path tempDir;

    private CoreApplication application;
    private Path processOutput;

    @BeforeEach
    void setUp() throws IOException {
        processOutput = tempDir.resolve("core-process.log");
        // Phases of 1 s are allowed here, so that the day/night cycle can run in real time.
        application = new CoreApplication(0, new Random(2026), TestMaps.bundled(), RoleCatalog.standard(),
                new MutableClock(), 1);
        application.start();
    }

    @AfterEach
    void tearDown() throws IOException {
        application.close();
    }

    @Test
    void switchesBetweenDayAndNightInRealTime() throws Exception {
        try (TestBackendClient backend = TestBackendClient.connect(application.port())) {
            backend.createGame("g1", "village", List.of("p1", "p2"), Map.of("villager", 1, "werewolf", 1), 1);
            assertEquals("DAY", backend.receive("GAME_CREATED").get("phase").asText());

            JsonNode night = backend.receive("PHASE_CHANGED");
            assertEquals("NIGHT", night.get("phase").asText(), "no vote on the first day");
            assertEquals(1, night.get("day").asInt());
            JsonNode day = backend.receive("PHASE_CHANGED");
            assertEquals("DAY", day.get("phase").asText());
            assertEquals(2, day.get("day").asInt());
            JsonNode vote = backend.receive("VOTE_RESULT");
            assertEquals(2, vote.get("day").asInt());
            assertEquals(0, vote.get("votes").size());
            assertEquals("NIGHT", backend.receive("PHASE_CHANGED").get("phase").asText());
        }
    }

    @Test
    void theDefaultApplicationRefusesPhasesShorterThanOneMinute() throws Exception {
        try (CoreApplication strict = new CoreApplication(0, new Random(1), TestMaps.bundled(),
                RoleCatalog.standard(), new MutableClock())) {
            strict.start();
            try (TestBackendClient backend = TestBackendClient.connect(strict.port())) {
                backend.createGame("g1", "village", List.of("p1", "p2"), Map.of("villager", 1, "werewolf", 1), 59);
                assertEquals("phase duration must be at least 60 seconds",
                        backend.receive("GAME_REJECTED").get("reason").asText());

                backend.createGame("g1", "village", List.of("p1", "p2"), Map.of("villager", 1, "werewolf", 1), 60);
                assertEquals(60, backend.receive("GAME_CREATED").get("phaseDurationSeconds").asInt());
            }
        }
    }

    @Test
    void playsSeveralGamesConcurrentlyUntilTheirEnd() throws Exception {
        try (TestBackendClient backend = TestBackendClient.connect(application.port())) {
            int gameCount = 5;
            for (int i = 0; i < gameCount; i++) {
                backend.createGame("game" + i, "village",
                        List.of("g" + i + "-p1", "g" + i + "-p2", "g" + i + "-p3", "g" + i + "-p4", "g" + i + "-p5"),
                        Map.of("villager", 3, "werewolf", 2));
            }
            Map<String, Map<String, String>> assignments = new HashMap<>();
            for (int i = 0; i < gameCount; i++) {
                JsonNode created = backend.receive("GAME_CREATED");
                Map<String, String> teams = new HashMap<>();
                created.get("teams").properties()
                        .forEach(entry -> teams.put(entry.getKey(), entry.getValue().asText()));
                assignments.put(created.get("gameId").asText(), teams);
            }
            assertEquals(gameCount, application.gameManager().runningGameCount());

            // Even games: wipe out the werewolves. Odd games: wipe out the villagers.
            Map<String, String> expectedWinners = new HashMap<>();
            int expectedMessages = 0;
            for (int i = 0; i < gameCount; i++) {
                String gameId = "game" + i;
                String victims = i % 2 == 0 ? "WEREWOLF" : "VILLAGER";
                expectedWinners.put(gameId, i % 2 == 0 ? "VILLAGER" : "WEREWOLF");
                for (Map.Entry<String, String> entry : assignments.get(gameId).entrySet()) {
                    if (entry.getValue().equals(victims)) {
                        backend.killPlayer(gameId, entry.getKey());
                        expectedMessages += 2; // PLAYER_KILLED, CORPSE_APPEARED
                    }
                }
                expectedMessages++; // GAME_ENDED
            }

            Map<String, String> actualWinners = new HashMap<>();
            for (int i = 0; i < expectedMessages; i++) {
                JsonNode message = backend.receive();
                String type = message.get("type").asText();
                assertNotEquals("EVENT_REJECTED", type, message.toString());
                if (type.equals("GAME_ENDED")) {
                    String gameId = message.get("gameId").asText();
                    actualWinners.put(gameId, message.get("winningTeam").asText());
                    List<String> winners = new ArrayList<>();
                    message.get("winners").forEach(node -> winners.add(node.asText()));
                    winners.forEach(winner -> assertEquals(message.get("winningTeam").asText(),
                            assignments.get(gameId).get(winner)));
                }
            }
            assertEquals(expectedWinners, actualWinners);
        }
        Await.until("every game thread destroyed", () -> application.gameManager().runningGameCount() == 0);
        for (int i = 0; i < 5; i++) {
            assertFalse(Await.threadAlive("game-game" + i));
        }
    }

    @Test
    void closingTheApplicationStopsGamesAndTellsTheBackend() throws Exception {
        try (TestBackendClient backend = TestBackendClient.connect(application.port())) {
            backend.createGame("g2", "village", List.of("p1", "p2"), Map.of("villager", 1, "werewolf", 1));
            backend.receive("GAME_CREATED");
            backend.createGame("g1", "village", List.of("p1", "p2"), Map.of("villager", 1, "werewolf", 1));
            backend.receive("GAME_CREATED");

            application.close();

            JsonNode shutdown = backend.receive("CORE_SHUTDOWN");
            assertEquals("core is shutting down", shutdown.get("reason").asText());
            List<String> interrupted = new ArrayList<>();
            shutdown.get("interruptedGames").forEach(node -> interrupted.add(node.asText()));
            assertEquals(List.of("g1", "g2"), interrupted);
            assertTrue(backend.isClosedByPeer());
        }
        assertEquals(0, application.gameManager().runningGameCount());
        assertFalse(Await.threadAlive("game-g1"));
        assertFalse(Await.threadAlive("game-g2"));
    }

    @Test
    void theShutdownHookTellsTheBackend() throws Exception {
        try (TestBackendClient backend = TestBackendClient.connect(application.port())) {
            backend.createGame("g1", "village", List.of("p1", "p2"), Map.of("villager", 1, "werewolf", 1));
            backend.receive("GAME_CREATED");

            Thread hook = CoreApplication.shutdownHook(application);
            assertEquals("core-shutdown", hook.getName());
            hook.start();
            hook.join(Duration.ofSeconds(10));

            JsonNode shutdown = backend.receive("CORE_SHUTDOWN");
            assertEquals("g1", shutdown.get("interruptedGames").get(0).asText());
            assertTrue(backend.isClosedByPeer());
        }
    }

    /**
     * Real signal on a real process: {@code destroy()} sends SIGTERM on Unix, which runs the hook.
     * (On Windows it is a hard kill that skips shutdown hooks, hence the restriction.)
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void sigtermTellsTheBackend() throws Exception {
        int port = freePort();
        Process process = startMain(String.valueOf(port));
        try (TestBackendClient backend = connectWithRetry(port)) {
            backend.createGame("g1", "village", List.of("p1", "p2"), Map.of("villager", 1, "werewolf", 1));
            backend.receive("GAME_CREATED");

            process.destroy();

            JsonNode shutdown = backend.receive("CORE_SHUTDOWN");
            assertEquals("g1", shutdown.get("interruptedGames").get(0).asText());
            assertTrue(backend.isClosedByPeer());
            assertTrue(process.waitFor(10, TimeUnit.SECONDS));
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    void closeIsIdempotentAndReleasesAwaitTermination() throws Exception {
        Thread waiter = Thread.ofPlatform().start(() -> {
            try {
                application.awaitTermination();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        application.close();
        application.close();

        waiter.join(Duration.ofSeconds(5));
        assertFalse(waiter.isAlive());
    }

    /**
     * Launches the real {@code main} in a separate JVM, as the backend deployment will.
     */
    @Test
    void mainListensOnThePortGivenAsArgument() throws Exception {
        int port = freePort();
        Process process = startMain(String.valueOf(port));
        try (TestBackendClient backend = connectWithRetry(port)) {
            backend.createGame("g1", "village", List.of("p1", "p2"), Map.of("villager", 1, "werewolf", 1));
            assertEquals("g1", backend.receive("GAME_CREATED").get("gameId").asText());
        } finally {
            process.destroy();
            process.waitFor(10, TimeUnit.SECONDS);
        }
        assertTrue(output().contains("core listening on port " + port), output());
    }

    @Test
    void mainRefusesInvalidArguments() throws Exception {
        Process process = startMain("not-a-port");

        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        assertEquals(CoreApplication.EXIT_USAGE, process.exitValue());
        assertTrue(output().contains("port must be a number"), output());
    }

    @Test
    void mainFailsWhenThePortIsBusy() throws Exception {
        try (ServerSocket busy = new ServerSocket(0)) {
            Process process = startMain(String.valueOf(busy.getLocalPort()));

            assertTrue(process.waitFor(30, TimeUnit.SECONDS));
            assertEquals(CoreApplication.EXIT_START_FAILURE, process.exitValue());
            assertTrue(output().contains("cannot listen on port " + busy.getLocalPort()), output());
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket probe = new ServerSocket(0)) {
            return probe.getLocalPort();
        }
    }

    /**
     * Starts {@code main} in a child JVM. Its stdout and stderr go to a temporary file (see
     * {@link #output()}), never to the console of the test run.
     */
    private Process startMain(String... args) throws IOException {
        String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
        List<String> command = new ArrayList<>(List.of(java,
                "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                "-cp", System.getProperty("java.class.path"),
                CoreApplication.class.getName()));
        command.addAll(List.of(args));
        return new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(processOutput.toFile())
                .start();
    }

    private String output() throws IOException {
        return Files.readString(processOutput, StandardCharsets.UTF_8);
    }

    private static TestBackendClient connectWithRetry(int port) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (true) {
            try {
                return TestBackendClient.connect(port);
            } catch (IOException e) {
                if (System.nanoTime() > deadline) {
                    throw e;
                }
                Thread.sleep(50);
            }
        }
    }
}
