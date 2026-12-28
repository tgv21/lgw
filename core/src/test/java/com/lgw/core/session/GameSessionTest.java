package com.lgw.core.session;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.Game;
import com.lgw.core.game.GameResult;
import com.lgw.core.game.GameStart;
import com.lgw.core.game.MarksReport;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.NameSuccessorEvent;
import com.lgw.core.game.event.RemoveCorpseEvent;
import com.lgw.core.game.event.SkipPhaseEvent;

import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.Await;
import com.lgw.core.testsupport.ManualPhaseScheduler;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.RecordingGameListener.Accepted;
import com.lgw.core.testsupport.RecordingGameListener.Ended;
import com.lgw.core.testsupport.RecordingGameListener.Marks;
import com.lgw.core.testsupport.RecordingGameListener.Notification;
import com.lgw.core.testsupport.RecordingGameListener.Rejected;
import com.lgw.core.testsupport.RecordingGameListener.Started;
import com.lgw.core.testsupport.RecordingGameListener.Updated;
import com.lgw.core.testsupport.RecordingGameListener;
import com.lgw.core.testsupport.TestGames;
import com.lgw.core.testsupport.TestLoggingConfiguration;
import com.lgw.core.testsupport.TestMaps;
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
    private ManualPhaseScheduler scheduler;
    private GameSession session;

    @BeforeEach
    void setUp() {
        listener = new RecordingGameListener();
        terminated = new AtomicReference<>();
        terminationLatch = new CountDownLatch(1);
        scheduler = new ManualPhaseScheduler();
        session = newSession(listener);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        session.stop();
        session.awaitTermination(TIMEOUT);
    }

    @Test
    void skippingAPhaseRestartsItsTimer() {
        session.start();
        scheduler.awaitScheduled(1);

        for (PlayerId player : List.of(V1, V2, W1)) {
            assertTrue(session.submit(new SkipPhaseEvent(player, true)));
        }
        List<Notification> skipped = listener.awaitCount(GAME_ID, 4);
        assertEquals(new GameUpdate.PhaseChanged(Phase.NIGHT, 1),
                assertInstanceOf(Accepted.class, skipped.get(3)).updates().getLast());

        // The night lasts its full duration: the timer of the day is gone, a new one runs.
        assertEquals(2, scheduler.periods().size());
        assertEquals(1, scheduler.activeCount());
        scheduler.fire();
        assertEquals(new GameUpdate.PhaseChanged(Phase.DAY, 2),
                assertInstanceOf(Updated.class, listener.awaitCount(GAME_ID, 5).get(4)).updates().getFirst());
    }

    @Test
    void aTieBreakIsShorterThanAPhase() {
        session.start();
        scheduler.awaitScheduled(1);
        session.submit(new UseAbilityEvent(W1, Ability.VOTE, V1));
        listener.awaitCount(GAME_ID, 2);
        scheduler.fire();
        scheduler.fire();
        session.submit(new UseAbilityEvent(W1, Ability.VOTE, V1));
        session.submit(new UseAbilityEvent(V1, Ability.VOTE, W1));
        listener.awaitCount(GAME_ID, 6);

        scheduler.fire();
        List<GameUpdate> tie = assertInstanceOf(Updated.class, listener.awaitCount(GAME_ID, 7).get(6)).updates();
        assertInstanceOf(GameUpdate.TieBreakStarted.class, tie.getFirst());
        scheduler.awaitScheduled(2);
        assertEquals(1, scheduler.activeCount());

        scheduler.fire();
        List<GameUpdate> night = assertInstanceOf(Updated.class, listener.awaitCount(GAME_ID, 8).get(7)).updates();
        assertEquals(new GameUpdate.PhaseChanged(Phase.NIGHT, 2), night.getLast());
        scheduler.awaitScheduled(3);
        assertEquals(1, scheduler.activeCount());
        assertEquals(scheduler.periods().getFirst(), scheduler.periods().getLast(), "a full night");
    }

    /** V1, elected mayor, dies during the first night, and their corpse is reported. */
    private void openSuccession() {
        session.start();
        scheduler.awaitScheduled(1);
        session.submit(new UseAbilityEvent(W1, Ability.VOTE, V1));
        listener.awaitCount(GAME_ID, 2);
        scheduler.fire();
        session.submit(new KillPlayerEvent(V1));
        session.submit(new RemoveCorpseEvent(V1));
        List<GameUpdate> opened = assertInstanceOf(Accepted.class, listener.awaitCount(GAME_ID, 5).get(4)).updates();
        assertEquals(new GameUpdate.SuccessionOpened(V1, Game.SUCCESSION_DURATION), opened.getLast());
        assertEquals(List.of(TestGames.PHASE, Game.SUCCESSION_DURATION), scheduler.periods());
        assertEquals(2, scheduler.activeCount(), "the phase goes on");
    }

    @Test
    void theSuccessorOfTheMayorIsDrawnWhenTheTimeIsUp() {
        openSuccession();

        scheduler.fire(); // both timers: daybreak, then the succession
        GameUpdate named = assertInstanceOf(Updated.class, listener.awaitCount(GAME_ID, 7).get(6)).updates().getFirst();
        assertTrue(assertInstanceOf(GameUpdate.MayorNamed.class, named).random());
        assertEquals(1, scheduler.activeCount());
    }

    @Test
    void namingASuccessorStopsTheTimer() {
        openSuccession();

        session.submit(new NameSuccessorEvent(V1, V2));
        listener.awaitCount(GAME_ID, 6);
        assertEquals(1, scheduler.activeCount());
        scheduler.fire();
        assertEquals(new GameUpdate.PhaseChanged(Phase.DAY, 2),
                assertInstanceOf(Updated.class, listener.awaitCount(GAME_ID, 7).get(6)).updates().getFirst());
    }

    private GameSession newSession(com.lgw.core.session.GameListener gameListener) {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        return new GameSession(newGame(roles), gameListener, s -> {
            terminated.set(s);
            terminationLatch.countDown();
        }, scheduler);
    }

    private static Game newGame(Map<PlayerId, Role> roles) {
        return TestGames.game(GAME_ID, roles, new MutableClock());
    }

    private static Accepted killed(PlayerId target) {
        return new Accepted(GAME_ID, kill(target), List.of(new GameUpdate.PlayerKilled(target, null, DeathCause.ADMIN),
                new GameUpdate.CorpseAppeared(target, "a")));
    }

    private static GameEvent kill(PlayerId target) {
        return new KillPlayerEvent(target);
    }

    @Test
    void notifiesTheStartFirstWithTheAssignments() {
        session.start();

        Started started = listener.awaitStarted(GAME_ID);
        assertEquals(Map.of(V1, Team.VILLAGER, V2, Team.VILLAGER, W1, Team.WEREWOLF), started.teams());
        assertEquals(StandardRoles.WEREWOLF, started.roles().get(W1));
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
    void schedulesTheDayNightCycleWithThePhaseDurationOfTheGame() {
        session.start();
        listener.awaitStarted(GAME_ID);

        scheduler.awaitScheduled(1);
        assertEquals(List.of(TestGames.PHASE), scheduler.periods());
        assertEquals(1, scheduler.activeCount());
    }

    @Test
    void switchesBetweenDayAndNightOnEachTick() {
        session.start();
        scheduler.awaitScheduled(1);

        scheduler.fire();
        scheduler.fire();
        scheduler.fire();

        List<Notification> notifications = listener.awaitCount(GAME_ID, 4);
        assertEquals(new Updated(GAME_ID, List.of(new GameUpdate.MayorElected(Map.of(), null),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 1))), notifications.get(1),
                "nobody voted for a mayor");
        assertEquals(new Updated(GAME_ID, List.of(new GameUpdate.PhaseChanged(Phase.DAY, 2))), notifications.get(2));
        assertEquals(new Updated(GAME_ID, List.of(new GameUpdate.VoteResult(2, Map.of(), null),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 2))), notifications.get(3));
    }

    @Test
    void appliesAbilitiesAccordingToThePhase() {
        session.start();
        scheduler.awaitScheduled(1);
        UseAbilityEvent mark = new UseAbilityEvent(W1, Ability.MARK, V1);

        session.submit(mark);
        scheduler.fire();
        session.submit(mark);

        List<Notification> notifications = listener.awaitCount(GAME_ID, 4);
        assertEquals(new Rejected(GAME_ID, mark, "MARK can only be used during the night"),
                notifications.get(1));
        assertInstanceOf(Updated.class, notifications.get(2));
        assertEquals(new Accepted(GAME_ID, mark, List.of(new GameUpdate.PlayerMarked(W1, V1))), notifications.get(3));
    }

    @Test
    void theMarkedPlayerDiesWhenTheNightEnds() {
        session.start();
        scheduler.awaitScheduled(1);
        scheduler.fire();
        session.submit(new UseAbilityEvent(W1, Ability.MARK, V1));
        listener.awaitCount(GAME_ID, 3);

        scheduler.fire();

        List<Notification> notifications = listener.awaitCount(GAME_ID, 4);
        assertEquals(new Updated(GAME_ID, List.of(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES),
                new GameUpdate.CorpseAppeared(V1, "a"), new GameUpdate.PhaseChanged(Phase.DAY, 2))), notifications.get(3));
    }

    @Test
    void reportsTheMarksAfterTheEventsSubmittedBefore() {
        session.start();
        scheduler.awaitScheduled(1);
        scheduler.fire();

        session.submit(new UseAbilityEvent(W1, Ability.MARK, V1));
        assertTrue(session.requestMarks());

        Marks marks = listener.await(Marks.class, m -> m.gameId().equals(GAME_ID));
        assertEquals(new MarksReport(GAME_ID, new GameTime(1, Phase.NIGHT), Map.of(V1, List.of(W1))), marks.report());
    }

    @Test
    void answersAPendingMarksRequestEvenOnceOver() throws InterruptedException {
        session.start();
        session.submit(kill(W1));
        session.requestMarks();

        assertEquals(Map.of(), listener.await(Marks.class, m -> m.gameId().equals(GAME_ID)).report().marks());
        session.awaitTermination(TIMEOUT);
        assertFalse(session.requestMarks(), "no request once over");
    }

    @Test
    void stopsTheCycleWhenTheGameEnds() throws InterruptedException {
        session.start();
        scheduler.awaitScheduled(1);

        session.submit(kill(W1));
        session.awaitTermination(TIMEOUT);

        assertEquals(0, scheduler.activeCount());
        scheduler.fire();
        assertTrue(listener.notificationsOf(GAME_ID).stream().noneMatch(Updated.class::isInstance));
    }

    @Test
    void stopsTheCycleWhenStopped() throws InterruptedException {
        session.start();
        scheduler.awaitScheduled(1);

        session.stop();
        session.awaitTermination(TIMEOUT);

        assertEquals(0, scheduler.activeCount());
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
    void aChangeOfTeamOutsideAnEventEndsTheGameAtTheNextPhaseTick() throws InterruptedException {
        Game game = newGame(Map.of(V1, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF));
        game.player(V1).orElseThrow().changeTeam(Team.WEREWOLF);
        RecordingGameListener ownListener = new RecordingGameListener();
        GameSession teamSession = new GameSession(game, ownListener, s -> { }, scheduler);
        teamSession.start();
        scheduler.awaitScheduled(1);
        assertTrue(teamSession.isRunning(), "nothing checks the teams before the first tick");

        scheduler.fire();

        assertEquals(Team.WEREWOLF, ownListener.awaitEnded(GAME_ID).result().winningTeam());
        assertTrue(teamSession.awaitTermination(TIMEOUT));
        assertTrue(ownListener.notificationsOf(GAME_ID).stream().noneMatch(Updated.class::isInstance),
                "no phase change once the game is over");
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
            public void onGameUpdated(GameId gameId, List<GameUpdate> updates) {
                throw new IllegalStateException("boom");
            }

            @Override
            public void onMarksReported(MarksReport report) {
                throw new IllegalStateException("boom");
            }

            @Override
            public void onGameEnded(GameResult result) {
                recorder.onGameEnded(result);
            }
        };
        session = newSession(failing);

        session.start();
        scheduler.awaitScheduled(1);
        scheduler.fire();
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
        Game game = newGame(Map.of(V1, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF));
        assertThrows(NullPointerException.class, () -> new GameSession(null, listener, s -> { }, scheduler));
        assertThrows(NullPointerException.class, () -> new GameSession(game, null, s -> { }, scheduler));
        assertThrows(NullPointerException.class, () -> new GameSession(game, listener, null, scheduler));
        assertThrows(NullPointerException.class, () -> new GameSession(game, listener, s -> { }, null));
        assertThrows(NullPointerException.class, () -> session.submit(null));
    }

    @Test
    void exposesItsGameId() {
        assertEquals(GAME_ID, session.gameId());
    }
}
