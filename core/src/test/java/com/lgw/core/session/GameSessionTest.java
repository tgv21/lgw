package com.lgw.core.session;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.Game;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.GameStart;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.testsupport.Await;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.RecordingGameListener;
import com.lgw.core.testsupport.TestLoggingConfiguration;
import com.lgw.core.testsupport.TestMaps;
import com.lgw.core.testsupport.RecordingGameListener.Accepted;
import com.lgw.core.testsupport.RecordingGameListener.Ended;
import com.lgw.core.testsupport.RecordingGameListener.Notification;
import com.lgw.core.testsupport.RecordingGameListener.Rejected;
import com.lgw.core.testsupport.RecordingGameListener.Started;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameSessionTest {

    private static final GameId GAME_ID = GameId.of("session-game");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private RecordingGameListener listener;
    private AtomicReference<GameSession> terminated;
    private CountDownLatch terminationLatch;
    private GameSession session;

    @BeforeEach
    void setUp() {
        listener = new RecordingGameListener();
        terminated = new AtomicReference<>();
        terminationLatch = new CountDownLatch(1);
        session = newSession(listener);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        session.stop();
        session.awaitTermination(TIMEOUT);
    }

    private GameSession newSession(com.lgw.core.session.GameListener gameListener) {
        Map<PlayerId, Team> assignments = new LinkedHashMap<>();
        assignments.put(V1, Team.VILLAGER);
        assignments.put(V2, Team.VILLAGER);
        assignments.put(W1, Team.WEREWOLF);
        return new GameSession(newGame(assignments), gameListener, s -> {
            terminated.set(s);
            terminationLatch.countDown();
        });
    }

    private static Game newGame(Map<PlayerId, Team> assignments) {
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        assignments.keySet().forEach(player -> positions.put(player, "a"));
        return new Game(GAME_ID, assignments, TestMaps.line(), positions, new MutableClock());
    }

    private static Accepted killed(PlayerId target) {
        return new Accepted(GAME_ID, kill(target), List.of(new GameUpdate.PlayerKilled(target)));
    }

    private static GameEvent kill(PlayerId target) {
        return new KillPlayerEvent(target);
    }

    @Test
    void notifiesTheStartFirstWithTheAssignments() {
        session.start();

        Started started = listener.awaitStarted(GAME_ID);
        assertEquals(Map.of(V1, Team.VILLAGER, V2, Team.VILLAGER, W1, Team.WEREWOLF), started.assignments());
        assertEquals(Map.of(V1, "a", V2, "a", W1, "a"), started.positions());
        assertEquals(TestMaps.LINE, started.start().mapName());
        assertInstanceOf(Started.class, listener.notificationsOf(GAME_ID).getFirst());
    }

    @Test
    void runsInADedicatedNamedThread() {
        session.start();
        listener.awaitStarted(GAME_ID);

        assertTrue(session.isRunning());
        assertTrue(Await.threadAlive("game-" + GAME_ID));
    }

    @Test
    void processesEventsInSubmissionOrder() {
        session.start();
        assertTrue(session.submit(kill(V1)));
        assertTrue(session.submit(kill(V1)));
        assertTrue(session.submit(kill(PlayerId.of("ghost"))));

        List<Notification> notifications = listener.awaitCount(GAME_ID, 4);

        assertEquals(killed(V1), notifications.get(1));
        assertEquals(new Rejected(GAME_ID, kill(V1), "player v1 is already dead"), notifications.get(2));
        assertEquals(new Rejected(GAME_ID, kill(PlayerId.of("ghost")), "unknown player: ghost"), notifications.get(3));
    }

    @Test
    void notifiesAMoveWithItsUpdate() {
        session.start();
        session.submit(new MovePlayerEvent(V1, "b"));

        List<Notification> notifications = listener.awaitCount(GAME_ID, 2);

        assertEquals(new Accepted(GAME_ID, new MovePlayerEvent(V1, "b"),
                List.of(new GameUpdate.PlayerMoved(V1, "a", "b"))), notifications.get(1));
    }

    @Test
    void endsAndDestroysItsThreadWhenOneTeamIsLeft() throws InterruptedException {
        session.start();
        session.submit(kill(W1));

        Ended ended = listener.awaitEnded(GAME_ID);
        assertEquals(new GameResult(GAME_ID, Team.VILLAGER, List.of(V1, V2)), ended.result());
        assertTrue(session.awaitTermination(TIMEOUT));
        assertFalse(session.isRunning());
        assertTrue(terminationLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));
        assertSame(session, terminated.get());
        assertFalse(Await.threadAlive("game-" + GAME_ID));
    }

    @Test
    void notifiesTheEndLast() throws InterruptedException {
        session.start();
        session.submit(kill(V1));
        session.submit(kill(V2));
        session.awaitTermination(TIMEOUT);

        List<Notification> notifications = listener.notificationsOf(GAME_ID);
        assertEquals(4, notifications.size());
        assertInstanceOf(Started.class, notifications.get(0));
        assertEquals(killed(V1), notifications.get(1));
        assertEquals(killed(V2), notifications.get(2));
        assertEquals(new Ended(new GameResult(GAME_ID, Team.WEREWOLF, List.of(W1))), notifications.get(3));
    }

    @Test
    void hasEndedOnlyWithAWinner() throws InterruptedException {
        session.start();
        listener.awaitStarted(GAME_ID);
        assertFalse(session.hasEnded());

        session.submit(kill(W1));
        session.awaitTermination(TIMEOUT);

        assertTrue(session.hasEnded());
    }

    @Test
    void aStoppedSessionHasNotEnded() throws InterruptedException {
        session.start();
        session.stop();
        session.awaitTermination(TIMEOUT);

        assertFalse(session.hasEnded());
    }

    @Test
    void refusesSubmissionsOnceOver() throws InterruptedException {
        session.start();
        session.submit(kill(W1));
        session.awaitTermination(TIMEOUT);

        assertFalse(session.submit(kill(V1)));
    }

    @Test
    void rejectsEventsQueuedBehindTheFinalOne() throws InterruptedException {
        // Queued before the thread starts: deterministic ordering.
        session.submit(kill(W1));
        session.submit(kill(V1));

        session.start();
        session.awaitTermination(TIMEOUT);

        List<Notification> notifications = listener.notificationsOf(GAME_ID);
        assertEquals(killed(W1), notifications.get(1));
        assertEquals(new Rejected(GAME_ID, kill(V1), "game is over"), notifications.get(2));
        assertInstanceOf(Ended.class, notifications.get(3));
    }

    @Test
    void stopsWithoutAWinner() throws InterruptedException {
        session.start();
        listener.awaitStarted(GAME_ID);

        session.stop();

        assertTrue(session.awaitTermination(TIMEOUT));
        assertTrue(terminationLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));
        assertTrue(listener.notificationsOf(GAME_ID).stream().noneMatch(Ended.class::isInstance));
        assertFalse(session.submit(kill(V1)));
    }

    @Test
    void rejectsPendingEventsWhenStopped() throws InterruptedException {
        session.stop();
        session.submit(kill(V1));
        // Submitted after stop() but before the thread drained the queue: still accepted for queuing.

        session.start();
        session.awaitTermination(TIMEOUT);

        assertTrue(listener.notificationsOf(GAME_ID).contains(new Rejected(GAME_ID, kill(V1), "game is over")));
    }

    @Test
    void survivesAFailingListener() throws InterruptedException, IOException {
        RecordingGameListener recorder = new RecordingGameListener();
        GameListener failing = new GameListener() {
            @Override
            public void onGameStarted(GameStart start) {
                throw new IllegalStateException("boom");
            }

            @Override
            public void onEventAccepted(GameId gameId, GameEvent event, List<GameUpdate> updates) {
                throw new IllegalStateException("boom");
            }

            @Override
            public void onEventRejected(GameId gameId, GameEvent event, String reason) {
                recorder.onEventRejected(gameId, event, reason);
            }

            @Override
            public void onGameEnded(GameResult result) {
                recorder.onGameEnded(result);
            }
        };
        session = newSession(failing);

        session.start();
        session.submit(kill(V1));
        session.submit(kill(W1));

        assertEquals(Team.VILLAGER, recorder.awaitEnded(GAME_ID).result().winningTeam());
        assertTrue(session.awaitTermination(TIMEOUT));
        // The failure is logged in the test log file, not on the console.
        String log = Files.readString(TestLoggingConfiguration.logFile(), StandardCharsets.UTF_8);
        assertTrue(log.contains("listener failed in game " + GAME_ID), log);
        assertTrue(log.contains("IllegalStateException: boom"), log);
    }

    @Test
    void cannotBeStartedTwice() {
        session.start();

        assertThrows(IllegalStateException.class, session::start);
    }

    @Test
    void awaitingANeverStartedSessionReturnsImmediately() throws InterruptedException {
        assertTrue(session.awaitTermination(Duration.ZERO));
        assertFalse(session.isRunning());
    }

    @Test
    void validatesItsArguments() {
        Game game = newGame(Map.of(V1, Team.VILLAGER, W1, Team.WEREWOLF));
        assertThrows(NullPointerException.class, () -> new GameSession(null, listener, s -> { }));
        assertThrows(NullPointerException.class, () -> new GameSession(game, null, s -> { }));
        assertThrows(NullPointerException.class, () -> new GameSession(game, listener, null));
        assertThrows(NullPointerException.class, () -> session.submit(null));
    }

    @Test
    void exposesItsGameId() {
        assertEquals(GAME_ID, session.gameId());
    }
}
