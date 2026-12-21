package com.lgw.core.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.lgw.core.config.ConfigurationValidator;
import com.lgw.core.config.GameConfiguration;
import com.lgw.core.config.InvalidConfigurationException;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.GameFactory;
import com.lgw.core.game.RoleAssigner;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.map.SpawnAssigner;
import com.lgw.core.role.Ability;
import com.lgw.core.role.RoleCatalog;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.Await;
import com.lgw.core.testsupport.ManualPhaseScheduler;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.RecordingGameListener;
import com.lgw.core.testsupport.RecordingGameListener.Accepted;
import com.lgw.core.testsupport.RecordingGameListener.Ended;
import com.lgw.core.testsupport.RecordingGameListener.Marks;
import com.lgw.core.testsupport.RecordingGameListener.Started;
import com.lgw.core.testsupport.RecordingGameListener.Updated;
import com.lgw.core.testsupport.TestEngine;
import com.lgw.core.testsupport.TestMaps;

class GameManagerTest {

    private RecordingGameListener listener;
    private GameManager manager;
    private ManualPhaseScheduler scheduler;

    @BeforeEach
    void setUp() {
        listener = new RecordingGameListener();
        scheduler = new ManualPhaseScheduler();
        manager = TestEngine.gameManager(TestMaps.catalog(), 3, new MutableClock(), listener, scheduler);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        assertTrue(manager.shutdown(Duration.ofSeconds(5)).allTerminated());
    }

    private static GameConfiguration configuration(String gameId, int villagers, int werewolves) {
        List<PlayerId> players = IntStream.rangeClosed(1, villagers + werewolves)
                .mapToObj(i -> PlayerId.of(gameId + "-p" + i)).toList();
        Map<String, Integer> roles = new LinkedHashMap<>();
        roles.put("villager", villagers);
        roles.put("werewolf", werewolves);
        return new GameConfiguration(GameId.of(gameId), TestMaps.LINE, players, roles, 30);
    }

    private static List<PlayerId> playersOf(Started started, Team team) {
        return started.teams().entrySet().stream()
                .filter(e -> e.getValue() == team).map(Map.Entry::getKey).toList();
    }

    private void killAll(GameId gameId, List<PlayerId> players) throws UnknownGameException {
        for (PlayerId player : players) {
            manager.submitEvent(gameId, new KillPlayerEvent(player));
        }
    }

    @Test
    void startsAValidGame() throws Exception {
        manager.createGame(configuration("g1", 3, 2));

        Started started = listener.awaitStarted(GameId.of("g1"));
        assertEquals(5, started.teams().size());
        assertEquals(2, playersOf(started, Team.WEREWOLF).size());
        assertTrue(manager.isRunning(GameId.of("g1")));
        assertEquals(1, manager.runningGameCount());
        assertTrue(Await.threadAlive("game-g1"));
    }

    @Test
    void placesEveryPlayerOnTheSpawnPointsOfTheMap() throws Exception {
        manager.createGame(configuration("g1", 3, 2));

        Started started = listener.awaitStarted(GameId.of("g1"));
        assertEquals(TestMaps.LINE, started.start().mapName());
        assertEquals(started.teams().keySet(), started.positions().keySet());
        assertTrue(started.positions().values().stream().allMatch("a"::equals));
    }

    @Test
    void routesMovesToTheGame() throws Exception {
        GameId gameId = GameId.of("g1");
        manager.createGame(configuration("g1", 1, 1));
        PlayerId player = listener.awaitStarted(gameId).teams().keySet().iterator().next();

        manager.submitEvent(gameId, new MovePlayerEvent(player, "b"));

        Accepted accepted = listener.await(Accepted.class, a -> a.gameId().equals(gameId));
        assertEquals(List.of(new GameUpdate.PlayerMoved(player, "a", "b")), accepted.updates());
    }

    @Test
    void givesEachPlayerARoleAndItsBaseTeam() throws Exception {
        manager.createGame(configuration("g1", 3, 2));

        Started started = listener.awaitStarted(GameId.of("g1"));
        assertEquals(2, started.roles().values().stream().filter(StandardRoles.WEREWOLF::equals).count());
        started.roles().forEach((player, role) -> assertEquals(role.baseTeam(), started.teams().get(player)));
        assertEquals(Phase.DAY, started.start().phase());
        assertEquals(Duration.ofSeconds(30), started.start().phaseDuration());
    }

    @Test
    void runsTheDayNightCycleOfEveryGame() throws Exception {
        manager.createGame(configuration("g1", 1, 1));
        manager.createGame(configuration("g2", 1, 1));
        scheduler.awaitScheduled(2);

        scheduler.fire();

        assertEquals(new Updated(GameId.of("g1"), List.of(new GameUpdate.VoteResult(1, Map.of(), null),
                        new GameUpdate.PhaseChanged(Phase.NIGHT, 1))),
                listener.await(Updated.class, u -> u.gameId().equals(GameId.of("g1"))));
        assertEquals(new Updated(GameId.of("g2"), List.of(new GameUpdate.VoteResult(1, Map.of(), null),
                        new GameUpdate.PhaseChanged(Phase.NIGHT, 1))),
                listener.await(Updated.class, u -> u.gameId().equals(GameId.of("g2"))));
    }

    @Test
    void aWerewolfKillsByMarkingAtNight() throws Exception {
        GameId gameId = GameId.of("g1");
        manager.createGame(configuration("g1", 1, 1));
        Started started = listener.awaitStarted(gameId);
        PlayerId werewolf = playersOf(started, Team.WEREWOLF).getFirst();
        PlayerId villager = playersOf(started, Team.VILLAGER).getFirst();
        scheduler.awaitScheduled(1);
        scheduler.fire();
        listener.await(Updated.class, u -> u.gameId().equals(gameId));

        manager.submitEvent(gameId, new UseAbilityEvent(werewolf, Ability.MARK, villager));
        Accepted accepted = listener.await(Accepted.class, a -> a.gameId().equals(gameId));
        assertEquals(List.of(new GameUpdate.PlayerMarked(werewolf, villager)), accepted.updates());
        manager.requestMarks(gameId);
        assertEquals(Map.of(villager, List.of(werewolf)),
                listener.await(Marks.class, m -> m.gameId().equals(gameId)).report().marks());

        scheduler.fire();

        Ended ended = listener.awaitEnded(gameId);
        assertEquals(Team.WEREWOLF, ended.result().winningTeam());
    }

    @Test
    void refusesMarksRequestsForUnknownGames() {
        assertThrows(UnknownGameException.class, () -> manager.requestMarks(GameId.of("ghost")));
    }

    @Test
    void refusesAConfigurationWithAnUnknownMap() {
        GameConfiguration configuration = new GameConfiguration(GameId.of("g1"), "atlantis",
                List.of(PlayerId.of("p1"), PlayerId.of("p2")), Map.of("villager", 1, "werewolf", 1), 30);

        InvalidConfigurationException error = assertThrows(InvalidConfigurationException.class,
                () -> manager.createGame(configuration));

        assertEquals("unknown map: atlantis", error.getMessage());
        assertEquals(0, manager.runningGameCount());
    }

    @Test
    void refusesAnIllegalConfiguration() {
        InvalidConfigurationException error = assertThrows(InvalidConfigurationException.class,
                () -> manager.createGame(configuration("g1", 3, 0)));

        assertEquals("role werewolf must have a positive player count", error.getMessage());
        assertFalse(manager.isRunning(GameId.of("g1")));
        assertEquals(0, manager.runningGameCount());
        assertTrue(listener.notifications().isEmpty());
    }

    @Test
    void refusesADuplicateGameId() throws Exception {
        manager.createGame(configuration("g1", 3, 2));

        InvalidConfigurationException error = assertThrows(InvalidConfigurationException.class,
                () -> manager.createGame(configuration("g1", 1, 1)));

        assertEquals("game id already in use: g1", error.getMessage());
        assertEquals(1, manager.runningGameCount());
    }

    @Test
    void refusesEventsForAnUnknownGame() {
        UnknownGameException error = assertThrows(UnknownGameException.class,
                () -> manager.submitEvent(GameId.of("nope"), new KillPlayerEvent(PlayerId.of("p1"))));

        assertEquals("unknown game: nope", error.getMessage());
    }

    @Test
    void runsAWholeGameAndForgetsItAtTheEnd() throws Exception {
        GameId gameId = GameId.of("g1");
        manager.createGame(configuration("g1", 3, 2));
        Started started = listener.awaitStarted(gameId);
        List<PlayerId> werewolves = playersOf(started, Team.WEREWOLF);

        killAll(gameId, werewolves);

        Ended ended = listener.awaitEnded(gameId);
        assertEquals(Team.VILLAGER, ended.result().winningTeam());
        assertEquals(playersOf(started, Team.VILLAGER), ended.result().winners());
        Await.until("game unregistered", () -> !manager.isRunning(gameId));
        Await.until("game thread destroyed", () -> !Await.threadAlive("game-g1"));
        assertEquals(0, manager.runningGameCount());
        assertThrows(UnknownGameException.class,
                () -> manager.submitEvent(gameId, new KillPlayerEvent(werewolves.getFirst())));
    }

    @Test
    void allowsReusingTheIdOfAFinishedGame() throws Exception {
        GameId gameId = GameId.of("g1");
        manager.createGame(configuration("g1", 1, 1));
        killAll(gameId, playersOf(listener.awaitStarted(gameId), Team.VILLAGER));
        listener.awaitEnded(gameId);
        Await.until("game unregistered", () -> !manager.isRunning(gameId));

        manager.createGame(configuration("g1", 1, 1));

        assertTrue(manager.isRunning(gameId));
    }

    @Test
    void runsManyGamesConcurrently() throws Exception {
        int gameCount = 25;
        ExecutorService backend = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> creations = new ArrayList<>();
            for (int i = 0; i < gameCount; i++) {
                String id = "game" + i;
                creations.add(backend.submit(() -> {
                    manager.createGame(configuration(id, 3, 2));
                    return null;
                }));
            }
            for (Future<?> creation : creations) {
                creation.get();
            }
            assertEquals(gameCount, manager.runningGameCount());

            List<Future<?>> kills = new ArrayList<>();
            for (int i = 0; i < gameCount; i++) {
                GameId gameId = GameId.of("game" + i);
                // Even games: werewolves win; odd games: villagers win.
                Team victims = i % 2 == 0 ? Team.VILLAGER : Team.WEREWOLF;
                kills.add(backend.submit(() -> {
                    killAll(gameId, playersOf(listener.awaitStarted(gameId), victims));
                    return null;
                }));
            }
            for (Future<?> kill : kills) {
                kill.get();
            }
        } finally {
            backend.shutdown();
        }

        for (int i = 0; i < gameCount; i++) {
            Team expectedWinner = i % 2 == 0 ? Team.WEREWOLF : Team.VILLAGER;
            assertEquals(expectedWinner, listener.awaitEnded(GameId.of("game" + i)).result().winningTeam());
        }
        Await.until("every game unregistered", () -> manager.runningGameCount() == 0);
    }

    @Test
    void shutdownStopsEveryRunningGame() throws Exception {
        manager.createGame(configuration("g1", 3, 2));
        manager.createGame(configuration("g2", 3, 2));
        listener.awaitStarted(GameId.of("g1"));
        listener.awaitStarted(GameId.of("g2"));

        ShutdownReport report = manager.shutdown(Duration.ofSeconds(5));

        assertTrue(report.allTerminated());
        assertEquals(List.of(GameId.of("g1"), GameId.of("g2")), report.interruptedGames());
        Await.until("every game unregistered", () -> manager.runningGameCount() == 0);
        assertFalse(Await.threadAlive("game-g1"));
        assertFalse(Await.threadAlive("game-g2"));
        assertTrue(listener.notifications().stream().noneMatch(Ended.class::isInstance));
    }

    @Test
    void shutdownReportsInterruptedGamesSortedById() throws Exception {
        for (String id : List.of("c", "a", "b")) {
            manager.createGame(configuration(id, 1, 1));
            listener.awaitStarted(GameId.of(id));
        }

        ShutdownReport report = manager.shutdown(Duration.ofSeconds(5));

        assertEquals(List.of(GameId.of("a"), GameId.of("b"), GameId.of("c")), report.interruptedGames());
    }

    @Test
    void finishedGamesAreNotReportedAsInterrupted() throws Exception {
        GameId finished = GameId.of("finished");
        manager.createGame(configuration("finished", 1, 1));
        killAll(finished, playersOf(listener.awaitStarted(finished), Team.WEREWOLF));
        listener.awaitEnded(finished);
        manager.createGame(configuration("running", 1, 1));
        listener.awaitStarted(GameId.of("running"));

        ShutdownReport report = manager.shutdown(Duration.ofSeconds(5));

        assertEquals(List.of(GameId.of("running")), report.interruptedGames());
    }

    @Test
    void aGameWhoseFinalEventIsQueuedStillEndsDuringShutdown() throws Exception {
        GameId gameId = GameId.of("g1");
        manager.createGame(configuration("g1", 1, 1));
        List<PlayerId> werewolves = playersOf(listener.awaitStarted(gameId), Team.WEREWOLF);
        killAll(gameId, werewolves);

        ShutdownReport report = manager.shutdown(Duration.ofSeconds(5));

        // Queued before the stop request: the game ends with a winner and is not interrupted.
        assertEquals(List.of(), report.interruptedGames());
        assertEquals(Team.VILLAGER, listener.awaitEnded(gameId).result().winningTeam());
    }

    @Test
    void refusesNewGamesOnceShuttingDown() throws Exception {
        manager.shutdown(Duration.ofSeconds(5));

        InvalidConfigurationException error = assertThrows(InvalidConfigurationException.class,
                () -> manager.createGame(configuration("late", 1, 1)));

        assertEquals("core is shutting down", error.getMessage());
        assertEquals(0, manager.runningGameCount());
    }

    @Test
    void shutdownWithoutGamesReportsNothing() throws Exception {
        ShutdownReport report = manager.shutdown(Duration.ofSeconds(5));

        assertEquals(new ShutdownReport(List.of(), true), report);
        assertEquals(report, manager.shutdown(Duration.ofSeconds(5)));
    }

    @Test
    void validatesItsDependencies() {
        ConfigurationValidator validator = new ConfigurationValidator(TestMaps.catalog(), RoleCatalog.standard());
        GameFactory factory = new GameFactory(new RoleAssigner(new Random()), new SpawnAssigner(new Random()),
                TestMaps.catalog(), RoleCatalog.standard(), new MutableClock(), new Random());
        assertThrows(NullPointerException.class, () -> new GameManager(null, factory, listener, scheduler));
        assertThrows(NullPointerException.class, () -> new GameManager(validator, null, listener, scheduler));
        assertThrows(NullPointerException.class, () -> new GameManager(validator, factory, null, scheduler));
        assertThrows(NullPointerException.class, () -> new GameManager(validator, factory, listener, null));
    }
}
