package com.lgw.backend.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.lgw.backend.testsupport.FakeCore;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class GameServiceTest {

    private static final String MAP = "hamlet";
    private static final Map<String, Integer> TEAMS = teams(2, 1);
    private static final List<String> PLAYERS = List.of("alice", "bob", "carol");
    private static final Map<String, String> ASSIGNMENTS = Map.of("alice", "VILLAGER", "bob", "VILLAGER", "carol", "WEREWOLF");
    private static final Map<String, String> POSITIONS = Map.of("alice", "barn", "bob", "orchard", "carol", "chapel");

    private final FakeCore core = new FakeCore();
    private final AtomicInteger ids = new AtomicInteger();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-20T12:00:00Z"));
    private final MapService maps = new MapService(core, Duration.ofMillis(500));
    private final GameService service = new GameService(core, maps, Duration.ofMillis(500), clock,
            () -> "g" + ids.incrementAndGet());

    {
        core.listen(List.<CoreEventListener>of(maps, service));
    }

    @AfterEach
    void stopFakeCore() {
        core.close();
    }

    private static Map<String, Integer> teams(int villagers, int werewolves) {
        Map<String, Integer> teams = new LinkedHashMap<>();
        teams.put("VILLAGER", villagers);
        teams.put("WEREWOLF", werewolves);
        return teams;
    }

    /** Core accepting every configuration (with {@link #ASSIGNMENTS} and {@link #POSITIONS}), kill and move. */
    private void coreAcceptsEverything() {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create ->
                    List.of(new CoreEvent.GameCreated(create.gameId(), create.map(), ASSIGNMENTS, POSITIONS));
            case CoreCommand.KillPlayer kill -> List.of(new CoreEvent.PlayerKilled(kill.gameId(), kill.target()));
            case CoreCommand.MovePlayer move -> List.of(new CoreEvent.PlayerMoved(move.gameId(), move.playerId(),
                    POSITIONS.get(move.playerId()), move.destination()));
            default -> core.answerMapQuery(command);
        };
    }

    private GameView startGame() {
        coreAcceptsEverything();
        return service.createGame(MAP, PLAYERS, TEAMS, "creator");
    }

    // --- Creation ---

    @Test
    void createGameSendsTheConfigurationAndReturnsTheRunningGame() {
        coreAcceptsEverything();

        GameView game = service.createGame(MAP, PLAYERS, TEAMS, "discord-42");

        assertThat(core.commands).containsExactly(new CoreCommand.CreateGame("g1", MAP, PLAYERS, TEAMS));
        assertThat(game.id()).isEqualTo("g1");
        assertThat(game.status()).isEqualTo(GameStatus.RUNNING);
        assertThat(game.map()).isEqualTo(MAP);
        assertThat(game.createdBy()).isEqualTo("discord-42");
        assertThat(game.createdAt()).isEqualTo(Instant.parse("2026-12-20T12:00:00Z"));
        // Players keep the order of the configuration, with the team and the place given by the core.
        assertThat(game.players()).containsExactly(
                new GameView.PlayerView("alice", "alice", null, "VILLAGER", true, "barn"),
                new GameView.PlayerView("bob", "bob", null, "VILLAGER", true, "orchard"),
                new GameView.PlayerView("carol", "carol", null, "WEREWOLF", true, "chapel"));
        assertThat(service.getGame("g1")).isEqualTo(game);
    }

    @Test
    void rejectedConfigurationThrowsWithTheCoreReason() {
        core.script = command -> List.of(new CoreEvent.GameRejected(
                ((CoreCommand.CreateGame) command).gameId(), "unknown map: atlantis"));

        assertThatThrownBy(() -> service.createGame("atlantis", PLAYERS, TEAMS, null))
                .isInstanceOf(GameRejectedException.class)
                .hasMessage("unknown map: atlantis");
        assertThat(service.listGames()).isEmpty();
    }

    @Test
    void creationTimesOutWhenTheCoreDoesNotAnswer() {
        assertThatThrownBy(() -> service.createGame(MAP, PLAYERS, TEAMS, null))
                .isInstanceOf(CoreUnavailableException.class)
                .hasMessageContaining("did not answer");
    }

    @Test
    void creationFailsWhenTheCoreCannotBeReached() {
        GameService unreachable = new GameService(command -> {
            throw new IOException("Connection refused");
        }, maps, Duration.ofMillis(500));

        assertThatThrownBy(() -> unreachable.createGame(MAP, PLAYERS, TEAMS, null))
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
                return List.of(new CoreEvent.GameCreated("g1", MAP, Map.of("a", "VILLAGER", "b", "WEREWOLF"),
                        Map.of("a", "barn", "b", "chapel")));
            }
            secondAnswered.complete(null);
            return List.of(new CoreEvent.GameRejected("g2", "not enough players"));
        };
        try (ExecutorService http = Executors.newFixedThreadPool(2)) {
            Future<GameView> first = http.submit(() -> service.createGame(MAP, List.of("a", "b"), teams(1, 1), null));
            Thread.sleep(50);
            Future<GameView> second = http.submit(() -> service.createGame(MAP, List.of("x"), teams(1, 1), null));

            assertThat(first.get(1, TimeUnit.SECONDS).id()).isEqualTo("g1");
            assertThatThrownBy(() -> second.get(1, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(GameRejectedException.class);
        }
    }

    // --- Map of a game ---

    @Test
    void theGameKeepsACopyOfItsMap() {
        coreAcceptsEverything();
        maps.refresh();
        GameView game = service.createGame(MAP, PLAYERS, TEAMS, null);
        int sent = core.commands.size();

        GameMap map = service.getGameMap(game.id());

        assertThat(map).isEqualTo(GameMap.from(FakeCore.HAMLET));
        assertThat(core.commands).as("served from the copy, without asking the core").hasSize(sent);
    }

    @Test
    void theGameMapDoesNotChangeWhenTheCoreMapsChange() {
        coreAcceptsEverything();
        maps.refresh();
        GameView game = service.createGame(MAP, PLAYERS, TEAMS, null);

        // A new version of the core changes the hamlet.
        core.catalog = List.of(new CoreEvent.MapDetails("hamlet", "rebuilt",
                List.of(new CoreEvent.MapDetails.Node("ruins", 9)), List.of(), Map.of(9, List.of("ruins"))));
        maps.refresh();

        assertThat(maps.getMap("hamlet").description()).isEqualTo("rebuilt");
        assertThat(service.getGameMap(game.id())).isEqualTo(GameMap.from(FakeCore.HAMLET));
    }

    @Test
    void theMapIsFetchedIfTheStoredMapsWereNotLoadedWhenTheGameStarted() {
        GameView game = startGame();   // maps never loaded

        assertThat(service.getGameMap(game.id()).name()).isEqualTo(MAP);
        int sent = core.commands.size();
        assertThat(service.getGameMap(game.id()).name()).isEqualTo(MAP);
        assertThat(core.commands).as("then kept with the game").hasSize(sent);
    }

    @Test
    void mapOfUnknownGameIsNotFound() {
        assertThatThrownBy(() -> service.getGameMap("nope")).isInstanceOf(GameNotFoundException.class);
    }

    @Test
    void playersAreShownWithTheGivenProfilesOrTheirId() {
        coreAcceptsEverything();

        GameView game = service.createGame(MAP, PLAYERS, TEAMS, "alice", Map.of(
                "alice", new PlayerProfile("Alice", "https://cdn/alice.png"),
                "bob", new PlayerProfile("Bob", null)));

        assertThat(game.players()).extracting(GameView.PlayerView::name).containsExactly("Alice", "Bob", "carol");
        assertThat(game.players()).extracting(GameView.PlayerView::avatarUrl)
                .containsExactly("https://cdn/alice.png", null, null);
    }

    // --- Kills ---
    @Test
    void aLivingPlayerKillsAnotherPlayer() {
        GameView game = startGame();

        GameView afterKill = service.killPlayer(game.id(), "carol", "bob");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.KillPlayer("g1", "bob"));
        assertThat(afterKill.players()).contains(new GameView.PlayerView("bob", "bob", null, "VILLAGER", false, null));
    }

    @Test
    void onlyLivingPlayersOfTheGameKillAndNotThemselves() {
        GameView game = startGame();
        service.killPlayer(game.id(), "carol", "bob");
        int sent = core.commands.size();

        assertThatThrownBy(() -> service.killPlayer(game.id(), "mallory", "alice"))
                .isInstanceOf(NotAllowedException.class).hasMessage("you are not a player of this game");
        assertThatThrownBy(() -> service.killPlayer(game.id(), "bob", "alice"))
                .isInstanceOf(NotAllowedException.class).hasMessage("dead players cannot kill");
        assertThatThrownBy(() -> service.killPlayer(game.id(), "alice", "alice"))
                .isInstanceOf(EventRejectedException.class).hasMessage("a player cannot kill themselves");
        assertThat(core.commands).hasSize(sent);
    }


    @Test
    void killSendsTheEventAndTheDeadPlayerLeavesTheMap() {
        GameView game = startGame();

        GameView afterKill = service.killPlayer(game.id(), "bob");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.KillPlayer("g1", "bob"));
        assertThat(afterKill.players()).contains(new GameView.PlayerView("bob", "bob", null, "VILLAGER", false, null));
        assertThat(afterKill.status()).isEqualTo(GameStatus.RUNNING);
    }

    @Test
    void killRejectedByTheRefereeThrowsWithTheCoreReason() {
        GameView game = startGame();
        core.script = command -> List.of(new CoreEvent.EventRejected("g1", "KILL_PLAYER", "player is already dead"));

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
                    .contains(new GameView.PlayerView("carol", "carol", null, "WEREWOLF", false, null));
        }
    }

    // --- Moves ---

    @Test
    void moveSendsTheEventAndUpdatesThePosition() {
        GameView game = startGame();

        GameView afterMove = service.movePlayer(game.id(), "alice", "well");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.MovePlayer("g1", "alice", "well"));
        assertThat(afterMove.players()).contains(new GameView.PlayerView("alice", "alice", null, "VILLAGER", true, "well"));
        assertThat(service.getGame(game.id()).players().getFirst().position()).isEqualTo("well");
    }

    @Test
    void moveRejectedByTheRefereeThrowsAndKeepsThePosition() {
        GameView game = startGame();
        core.script = command -> List.of(new CoreEvent.EventRejected("g1", "MOVE_PLAYER", "chapel is not adjacent to barn"));

        assertThatThrownBy(() -> service.movePlayer(game.id(), "alice", "chapel"))
                .isInstanceOf(EventRejectedException.class)
                .hasMessage("chapel is not adjacent to barn");
        assertThat(service.getGame(game.id()).players().getFirst().position()).isEqualTo("barn");
    }

    @Test
    void moveInEndedGameIsRejectedWithoutAskingTheCore() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.GameEnded(game.id(), "VILLAGER", List.of("alice", "bob")));
        int sent = core.commands.size();

        assertThatThrownBy(() -> service.movePlayer(game.id(), "alice", "well"))
                .isInstanceOf(EventRejectedException.class)
                .hasMessage("game is over");
        assertThat(core.commands).hasSize(sent);
    }

    @Test
    void rejectionsAreMatchedWithTheirEventType() throws Exception {
        GameView game = startGame();
        // A move and a kill are pending at the same time; the core refuses the move and accepts the kill.
        // The core does not answer by itself: the test answers once both events are pending.
        core.script = command -> List.of();
        try (ExecutorService http = Executors.newFixedThreadPool(2)) {
            Future<GameView> kill = http.submit(() -> service.killPlayer(game.id(), "carol"));
            Future<GameView> move = http.submit(() -> service.movePlayer(game.id(), "alice", "well"));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (core.commandsOf(CoreCommand.KillPlayer.class).isEmpty()
                    || core.commandsOf(CoreCommand.MovePlayer.class).isEmpty()) {
                assertThat(System.nanoTime()).as("both events sent").isLessThan(deadline);
                Thread.sleep(5);
            }

            // The rejection names its event type: it must go to the move, even though the kill is older.
            core.push(new CoreEvent.EventRejected(game.id(), "MOVE_PLAYER", "too soon"),
                    new CoreEvent.PlayerKilled(game.id(), "carol"));

            assertThatThrownBy(() -> move.get(1, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(EventRejectedException.class)
                    .hasMessageContaining("too soon");
            assertThat(kill.get(1, TimeUnit.SECONDS).players())
                    .contains(new GameView.PlayerView("carol", "carol", null, "WEREWOLF", false, null));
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
            Future<GameView> creation = http.submit(() -> service.createGame(MAP, PLAYERS, TEAMS, null));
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
                new CoreEvent.PlayerMoved("ghost", "p1", "a", "b"),
                new CoreEvent.GameEnded("ghost", "VILLAGER", List.of("p1")),
                new CoreEvent.EventRejected(null, "KILL_PLAYER", "game id is missing"),
                new CoreEvent.Error("malformed message"));

        assertThat(service.listGames()).isEmpty();
    }

    @Test
    void listGamesReturnsMostRecentFirst() {
        coreAcceptsEverything();

        service.createGame(MAP, PLAYERS, TEAMS, null);
        clock.advance(Duration.ofMinutes(1));
        service.createGame(MAP, PLAYERS, TEAMS, null);
        clock.advance(Duration.ofMinutes(1));
        service.createGame(MAP, PLAYERS, TEAMS, null);

        assertThat(service.listGames()).extracting(GameView::id).containsExactly("g3", "g2", "g1");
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
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
