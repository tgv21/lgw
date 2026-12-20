package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lgw.backend.core.CoreCommandSender;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.game.GameExceptions.CoreUnavailableException;
import com.lgw.backend.game.GameExceptions.EventRejectedException;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class GameServiceTest {

    private static final Map<String, Integer> TEAMS = teams(2, 1);
    private static final List<String> PLAYERS = List.of("alice", "bob", "carol");
    private static final Map<String, String> ASSIGNMENTS = Map.of("alice", "VILLAGER", "bob", "VILLAGER", "carol", "WEREWOLF");

    /**
     * Fake core: records the commands and answers each one with the events {@code script} returns,
     * delivered to the service on a separate thread, like the reader thread of the real connection.
     */
    private final class FakeCore implements CoreCommandSender {
        final List<CoreCommand> commands = Collections.synchronizedList(new ArrayList<>());
        final ExecutorService readerThread = Executors.newSingleThreadExecutor();
        volatile Function<CoreCommand, List<CoreEvent>> script = command -> List.of();
        /** The service the answers go to. */
        volatile GameService receiver;

        @Override
        public void send(CoreCommand command) {
            commands.add(command);
            List<CoreEvent> answer = script.apply(command);
            readerThread.execute(() -> answer.forEach(receiver::onEvent));
        }

        /** Pushes events as if the core sent them on its own. */
        void push(CoreEvent... events) throws Exception {
            readerThread.submit(() -> List.of(events).forEach(receiver::onEvent)).get(1, TimeUnit.SECONDS);
        }
    }

    private final FakeCore core = new FakeCore();
    private final AtomicInteger ids = new AtomicInteger();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);
    private final GameService service = new GameService(core, Duration.ofMillis(500), clock, () -> "g" + ids.incrementAndGet());

    {
        core.receiver = service;
    }

    @AfterEach
    void stopFakeCore() {
        core.readerThread.shutdownNow();
    }

    private static Map<String, Integer> teams(int villagers, int werewolves) {
        Map<String, Integer> teams = new LinkedHashMap<>();
        teams.put("VILLAGER", villagers);
        teams.put("WEREWOLF", werewolves);
        return teams;
    }

    /** Core accepting every configuration with {@link #ASSIGNMENTS} and every kill. */
    private void coreAcceptsEverything() {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> List.of(new CoreEvent.GameCreated(create.gameId(), ASSIGNMENTS));
            case CoreCommand.KillPlayer kill -> List.of(new CoreEvent.PlayerKilled(kill.gameId(), kill.target()));
        };
    }

    private GameView startGame() {
        coreAcceptsEverything();
        return service.createGame(PLAYERS, TEAMS, "creator");
    }

    // --- Creation ---

    @Test
    void createGameSendsTheConfigurationAndReturnsTheRunningGame() {
        coreAcceptsEverything();

        GameView game = service.createGame(PLAYERS, TEAMS, "discord-42");

        assertThat(core.commands).containsExactly(new CoreCommand.CreateGame("g1", PLAYERS, TEAMS));
        assertThat(game.id()).isEqualTo("g1");
        assertThat(game.status()).isEqualTo(GameStatus.RUNNING);
        assertThat(game.createdBy()).isEqualTo("discord-42");
        assertThat(game.createdAt()).isEqualTo(Instant.parse("2026-12-20T12:00:00Z"));
        // Players keep the order of the configuration, with the team given by the core.
        assertThat(game.players()).containsExactly(
                new GameView.PlayerView("alice", "VILLAGER", true),
                new GameView.PlayerView("bob", "VILLAGER", true),
                new GameView.PlayerView("carol", "WEREWOLF", true));
        assertThat(service.getGame("g1")).isEqualTo(game);
    }

    @Test
    void rejectedConfigurationThrowsWithTheCoreReason() {
        core.script = command -> List.of(new CoreEvent.GameRejected(command.gameId(), "at least 2 teams are required"));

        assertThatThrownBy(() -> service.createGame(PLAYERS, Map.of("VILLAGER", 3), null))
                .isInstanceOf(GameRejectedException.class)
                .hasMessage("at least 2 teams are required");
        assertThat(service.listGames()).isEmpty();
    }

    @Test
    void creationTimesOutWhenTheCoreDoesNotAnswer() {
        assertThatThrownBy(() -> service.createGame(PLAYERS, TEAMS, null))
                .isInstanceOf(CoreUnavailableException.class)
                .hasMessageContaining("did not answer");
    }

    @Test
    void creationFailsWhenTheCoreCannotBeReached() {
        GameService unreachable = new GameService(command -> {
            throw new IOException("Connection refused");
        }, Duration.ofMillis(500));

        assertThatThrownBy(() -> unreachable.createGame(PLAYERS, TEAMS, null))
                .isInstanceOf(CoreUnavailableException.class)
                .hasMessageContaining("Connection refused");
    }

    @Test
    void answersOfOtherGamesAreNotMixedUp() throws Exception {
        // The core answers the second creation first.
        CompletableFuture<Void> secondAnswered = new CompletableFuture<>();
        core.script = command -> {
            CoreCommand.CreateGame create = (CoreCommand.CreateGame) command;
            if (create.gameId().equals("g1")) {
                secondAnswered.join();
                return List.of(new CoreEvent.GameCreated("g1", Map.of("a", "VILLAGER", "b", "WEREWOLF")));
            }
            secondAnswered.complete(null);
            return List.of(new CoreEvent.GameRejected("g2", "not enough players"));
        };
        try (ExecutorService http = Executors.newFixedThreadPool(2)) {
            Future<GameView> first = http.submit(() -> service.createGame(List.of("a", "b"), teams(1, 1), null));
            Thread.sleep(50);
            Future<GameView> second = http.submit(() -> service.createGame(List.of("x"), teams(1, 1), null));

            assertThat(first.get(1, TimeUnit.SECONDS).id()).isEqualTo("g1");
            assertThatThrownBy(() -> second.get(1, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(GameRejectedException.class);
        }
    }

    // --- Kills ---

    @Test
    void killSendsTheEventAndReturnsTheUpdatedGame() {
        GameView game = startGame();

        GameView afterKill = service.killPlayer(game.id(), "bob");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.KillPlayer("g1", "bob"));
        assertThat(afterKill.players()).contains(new GameView.PlayerView("bob", "VILLAGER", false));
        assertThat(afterKill.status()).isEqualTo(GameStatus.RUNNING);
    }

    @Test
    void killRejectedByTheRefereeThrowsWithTheCoreReason() {
        GameView game = startGame();
        core.script = command -> List.of(new CoreEvent.EventRejected(command.gameId(), "KILL_PLAYER", "player is already dead"));

        assertThatThrownBy(() -> service.killPlayer(game.id(), "bob"))
                .isInstanceOf(EventRejectedException.class)
                .hasMessage("player is already dead");
        assertThat(service.getGame(game.id()).players()).allMatch(GameView.PlayerView::alive);
    }

    @Test
    void killInUnknownGameIsNotSent() {
        assertThatThrownBy(() -> service.killPlayer("nope", "bob")).isInstanceOf(GameNotFoundException.class);
        assertThat(core.commands).isEmpty();
    }

    @Test
    void killInEndedGameIsRejectedWithoutAskingTheCore() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.GameEnded(game.id(), "VILLAGER", List.of("alice", "bob")));
        int sent = core.commands.size();

        assertThatThrownBy(() -> service.killPlayer(game.id(), "carol"))
                .isInstanceOf(EventRejectedException.class)
                .hasMessage("game is over");
        assertThat(core.commands).hasSize(sent);
    }

    @Test
    void concurrentKillsAreMatchedWithTheirOwnAnswer() throws Exception {
        GameView game = startGame();
        // The core rejects "alice" and accepts "carol": answers come in the order the kills were sent.
        core.script = command -> {
            CoreCommand.KillPlayer kill = (CoreCommand.KillPlayer) command;
            return kill.target().equals("alice")
                    ? List.of(new CoreEvent.EventRejected(kill.gameId(), "KILL_PLAYER", "protected tonight"))
                    : List.of(new CoreEvent.PlayerKilled(kill.gameId(), kill.target()));
        };
        try (ExecutorService http = Executors.newFixedThreadPool(2)) {
            Future<GameView> killAlice = http.submit(() -> service.killPlayer(game.id(), "alice"));
            Future<GameView> killCarol = http.submit(() -> service.killPlayer(game.id(), "carol"));

            assertThatThrownBy(() -> killAlice.get(1, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(EventRejectedException.class)
                    .hasMessageContaining("protected tonight");
            assertThat(killCarol.get(1, TimeUnit.SECONDS).players())
                    .contains(new GameView.PlayerView("carol", "WEREWOLF", false));
        }
    }

    // --- Messages the core sends on its own ---

    @Test
    void gameEndedRecordsTheWinners() throws Exception {
        GameView game = startGame();
        service.killPlayer(game.id(), "carol");

        core.push(new CoreEvent.GameEnded(game.id(), "VILLAGER", List.of("alice", "bob")));

        GameView ended = service.getGame(game.id());
        assertThat(ended.status()).isEqualTo(GameStatus.ENDED);
        assertThat(ended.winningTeam()).isEqualTo("VILLAGER");
        assertThat(ended.winners()).containsExactly("alice", "bob");
    }

    @Test
    void coreShutdownInterruptsTheListedGames() throws Exception {
        startGame();
        startGame();

        core.push(new CoreEvent.CoreShutdown("core is shutting down", List.of("g1")));

        assertThat(service.getGame("g1").status()).isEqualTo(GameStatus.INTERRUPTED);
        assertThat(service.getGame("g1").interruptionReason()).contains("core is shutting down");
        assertThat(service.getGame("g2").status()).isEqualTo(GameStatus.RUNNING);
    }

    @Test
    void pendingOperationsFailAtOnceWhenTheConnectionIsLost() throws Exception {
        try (ExecutorService http = Executors.newSingleThreadExecutor()) {
            Future<GameView> creation = http.submit(() -> service.createGame(PLAYERS, TEAMS, null));
            while (core.commands.isEmpty()) {
                Thread.sleep(5);
            }

            service.onCoreDisconnected("closed by core");

            assertThatThrownBy(() -> creation.get(200, TimeUnit.MILLISECONDS))
                    .hasCauseInstanceOf(CoreUnavailableException.class)
                    .hasMessageContaining("closed by core");
        }
    }

    @Test
    void messagesAboutUnknownGamesAreIgnored() throws Exception {
        core.push(new CoreEvent.PlayerKilled("ghost", "p1"),
                new CoreEvent.GameEnded("ghost", "VILLAGER", List.of("p1")),
                new CoreEvent.EventRejected(null, "KILL_PLAYER", "game id is missing"),
                new CoreEvent.Error("malformed message"));

        assertThat(service.listGames()).isEmpty();
    }

    @Test
    void listGamesReturnsMostRecentFirst() {
        coreAcceptsEverything();
        MutableClock time = new MutableClock(Instant.parse("2026-12-20T12:00:00Z"));
        GameService games = new GameService(core, Duration.ofMillis(500), time, () -> "g" + ids.incrementAndGet());
        core.receiver = games;

        games.createGame(PLAYERS, TEAMS, null);
        time.advance(Duration.ofMinutes(1));
        games.createGame(PLAYERS, TEAMS, null);
        time.advance(Duration.ofMinutes(1));
        games.createGame(PLAYERS, TEAMS, null);

        assertThat(games.listGames()).extracting(GameView::id).containsExactly("g3", "g2", "g1");
    }

    /** A clock the test moves forward. */
    private static final class MutableClock extends Clock {
        private volatile Instant now;

        MutableClock(Instant start) {
            now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }
}
