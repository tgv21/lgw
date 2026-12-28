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
import com.lgw.backend.role.GameRole;
import com.lgw.backend.testsupport.FakeCore;
import com.lgw.backend.testsupport.MutableClock;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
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
    private static final Map<String, Integer> ROLES = roles(2, 1);
    private static final int PHASE = 60;
    private static final List<String> PLAYERS = List.of("alice", "bob", "carol");
    private static final Map<String, String> ROLE_OF = Map.of("alice", "villager", "bob", "villager", "carol", "werewolf");
    private static final Map<String, String> TEAM_OF = Map.of("alice", "VILLAGER", "bob", "VILLAGER", "carol", "WEREWOLF");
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

    private static Map<String, Integer> roles(int villagers, int werewolves) {
        Map<String, Integer> roles = new LinkedHashMap<>();
        roles.put("villager", villagers);
        roles.put("werewolf", werewolves);
        return roles;
    }

    /** {@code GAME_CREATED} on day 1, in the day. */
    private static CoreEvent.GameCreated created(String gameId, Map<String, String> roles, Map<String, String> teams,
                                                 Map<String, String> positions) {
        return new CoreEvent.GameCreated(gameId, MAP, roles, teams, positions, "DAY", 1, PHASE);
    }

    /**
     * Core accepting every configuration (with {@link #ROLE_OF}, {@link #TEAM_OF} and {@link #POSITIONS}),
     * admin kill, ability (a mark, or a vote) and move.
     */
    private void coreAcceptsEverything() {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create ->
                    List.of(created(create.gameId(), ROLE_OF, TEAM_OF, POSITIONS));
            case CoreCommand.KillPlayer kill ->
                    List.of(new CoreEvent.PlayerKilled(kill.gameId(), kill.target(), null, "ADMIN"));
            case CoreCommand.UseAbility use when "VOTE".equals(use.ability()) ->
                    List.of(new CoreEvent.VoteCast(use.gameId(), use.playerId()));
            case CoreCommand.UseAbility use ->
                    List.of(new CoreEvent.PlayerMarked(use.gameId(), use.playerId(), use.target()));
            case CoreCommand.MovePlayer move -> List.of(new CoreEvent.PlayerMoved(move.gameId(), move.playerId(),
                    POSITIONS.get(move.playerId()), move.destination()));
            default -> core.answerMapQuery(command);
        };
    }

    private GameView startGame() {
        coreAcceptsEverything();
        return service.createGame(MAP, PLAYERS, ROLES, PHASE, "creator");
    }

    // --- Creation ---

    @Test
    void createGameSendsTheConfigurationAndReturnsTheRunningGame() {
        coreAcceptsEverything();

        GameView game = service.createGame(MAP, PLAYERS, ROLES, PHASE, "discord-42");

        assertThat(core.commands).containsExactly(new CoreCommand.CreateGame("g1", MAP, PLAYERS, ROLES, PHASE, 20));
        assertThat(game.id()).isEqualTo("g1");
        assertThat(game.status()).isEqualTo(GameStatus.RUNNING);
        assertThat(game.map()).isEqualTo(MAP);
        assertThat(game.createdBy()).isEqualTo("discord-42");
        assertThat(game.createdAt()).isEqualTo(Instant.parse("2026-12-20T12:00:00Z"));
        // Players keep the order of the configuration, with the role, the team and the place given by the core.
        assertThat(game.players()).containsExactly(
                new GameView.PlayerView("alice", "alice", null, "villager", "VILLAGER", true, "barn", null),
                new GameView.PlayerView("bob", "bob", null, "villager", "VILLAGER", true, "orchard", null),
                new GameView.PlayerView("carol", "carol", null, "werewolf", "WEREWOLF", true, "chapel", null));
        assertThat(service.getGame("g1")).isEqualTo(game);
    }

    @Test
    void rejectedConfigurationThrowsWithTheCoreReason() {
        core.script = command -> List.of(new CoreEvent.GameRejected(
                ((CoreCommand.CreateGame) command).gameId(), "unknown map: atlantis"));

        assertThatThrownBy(() -> service.createGame("atlantis", PLAYERS, ROLES, PHASE, null))
                .isInstanceOf(GameRejectedException.class)
                .hasMessage("unknown map: atlantis");
        assertThat(service.listGames()).isEmpty();
    }

    @Test
    void creationTimesOutWhenTheCoreDoesNotAnswer() {
        assertThatThrownBy(() -> service.createGame(MAP, PLAYERS, ROLES, PHASE, null))
                .isInstanceOf(CoreUnavailableException.class)
                .hasMessageContaining("did not answer");
    }

    @Test
    void creationFailsWhenTheCoreCannotBeReached() {
        GameService unreachable = new GameService(command -> {
            throw new IOException("Connection refused");
        }, maps, Duration.ofMillis(500));

        assertThatThrownBy(() -> unreachable.createGame(MAP, PLAYERS, ROLES, PHASE, null))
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
                return List.of(created("g1", Map.of("a", "villager", "b", "werewolf"),
                        Map.of("a", "VILLAGER", "b", "WEREWOLF"), Map.of("a", "barn", "b", "chapel")));
            }
            secondAnswered.complete(null);
            return List.of(new CoreEvent.GameRejected("g2", "not enough players"));
        };
        try (ExecutorService http = Executors.newFixedThreadPool(2)) {
            Future<GameView> first = http.submit(() -> service.createGame(MAP, List.of("a", "b"), roles(1, 1), PHASE, null));
            Thread.sleep(50);
            Future<GameView> second = http.submit(() -> service.createGame(MAP, List.of("x"), roles(1, 1), PHASE, null));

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
        GameView game = service.createGame(MAP, PLAYERS, ROLES, PHASE, null);
        int sent = core.commands.size();

        GameMap map = service.getGameMap(game.id());

        assertThat(map).isEqualTo(GameMap.from(FakeCore.HAMLET));
        assertThat(core.commands).as("served from the copy, without asking the core").hasSize(sent);
    }

    @Test
    void theGameMapDoesNotChangeWhenTheCoreMapsChange() {
        coreAcceptsEverything();
        maps.refresh();
        GameView game = service.createGame(MAP, PLAYERS, ROLES, PHASE, null);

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

        GameView game = service.createGame(MAP, PLAYERS, ROLES, PHASE, "alice", Map.of(
                "alice", new PlayerProfile("Alice", "https://cdn/alice.png"),
                "bob", new PlayerProfile("Bob", null)));

        assertThat(game.players()).extracting(GameView.PlayerView::name).containsExactly("Alice", "Bob", "carol");
        assertThat(game.players()).extracting(GameView.PlayerView::avatarUrl)
                .containsExactly("https://cdn/alice.png", null, null);
    }

    // --- Abilities ---

    @Test
    void aWerewolfMarksAPlayerWhoStaysAliveUntilTheEndOfTheNight() {
        GameView game = startGame();

        GameView afterMark = service.useAbility(game.id(), "carol", "MARK", "bob");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.UseAbility("g1", "carol", "MARK", "bob"));
        assertThat(afterMark.players()).allMatch(GameView.PlayerView::alive);
    }

    @Test
    void onlyLivingPlayersOfTheGameUseAbilities() {
        GameView game = startGame();
        service.killPlayer(game.id(), "bob");
        int sent = core.commands.size();

        assertThatThrownBy(() -> service.useAbility(game.id(), "mallory", "MARK", "alice"))
                .isInstanceOf(NotAllowedException.class).hasMessage("you are not a player of this game");
        assertThatThrownBy(() -> service.useAbility(game.id(), "bob", "MARK", "alice"))
                .isInstanceOf(NotAllowedException.class).hasMessage("dead players cannot use abilities");
        assertThat(core.commands).hasSize(sent);
    }

    @Test
    void abilityRejectedByTheRefereeThrowsWithTheCoreReason() {
        GameView game = startGame();
        core.script = command -> List.of(new CoreEvent.EventRejected("g1", "USE_ABILITY",
                "player bob is already marked by carol"));

        assertThatThrownBy(() -> service.useAbility(game.id(), "carol", "MARK", "bob"))
                .isInstanceOf(EventRejectedException.class)
                .hasMessage("player bob is already marked by carol");
        assertThat(service.getGame(game.id()).players()).allMatch(GameView.PlayerView::alive);
    }

    @Test
    void aMarkAndAnAdminKillOfTheSameTargetGetTheirOwnAnswer() throws Exception {
        GameView game = startGame();
        core.script = command -> List.of();
        try (ExecutorService http = Executors.newFixedThreadPool(2)) {
            Future<GameView> mark = http.submit(() -> service.useAbility(game.id(), "carol", "MARK", "bob"));
            Future<GameView> admin = http.submit(() -> service.killPlayer(game.id(), "bob"));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (core.commandsOf(CoreCommand.UseAbility.class).isEmpty()
                    || core.commandsOf(CoreCommand.KillPlayer.class).isEmpty()) {
                assertThat(System.nanoTime()).as("both events sent").isLessThan(deadline);
                Thread.sleep(5);
            }

            core.push(new CoreEvent.PlayerKilled(game.id(), "bob", null, "ADMIN"));
            assertThat(mark.isDone()).as("a death does not answer a mark").isFalse();
            assertThat(admin.get(1, TimeUnit.SECONDS).players().get(1).deathCause()).isEqualTo("ADMIN");

            core.push(new CoreEvent.PlayerMarked(game.id(), "carol", "bob"));
            assertThat(mark.get(1, TimeUnit.SECONDS).status()).isEqualTo(GameStatus.RUNNING);
        }
    }

    @Test
    void theMostMarkedPlayerDiesAtTheEndOfTheNightWithoutAnsweringAWaitingAdminKill() throws Exception {
        GameView game = startGame();
        core.script = command -> List.of();
        try (ExecutorService http = Executors.newSingleThreadExecutor()) {
            Future<GameView> admin = http.submit(() -> service.killPlayer(game.id(), "bob"));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (core.commandsOf(CoreCommand.KillPlayer.class).isEmpty()) {
                assertThat(System.nanoTime()).as("kill sent").isLessThan(deadline);
                Thread.sleep(5);
            }

            // The kill of the werewolves has no killer either, but it answers no event.
            core.push(new CoreEvent.PlayerKilled(game.id(), "bob", null, "WEREWOLVES"),
                    new CoreEvent.PhaseChanged(game.id(), "DAY", 2));
            assertThat(admin.isDone()).isFalse();
            GameView.PlayerView bob = service.getGame(game.id()).players().get(1);
            assertThat(bob.alive()).isFalse();
            assertThat(bob.position()).isNull();
            assertThat(bob.deathCause()).isEqualTo("WEREWOLVES");
            assertThat(bob.killedBy()).isNull();

            core.push(new CoreEvent.EventRejected(game.id(), "KILL_PLAYER", "player is already dead"));
            assertThatThrownBy(() -> admin.get(1, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(EventRejectedException.class);
        }
    }

    // --- Marks ---

    @Test
    void theMarksAreAskedToTheCore() {
        GameView game = startGame();
        core.script = command -> command instanceof CoreCommand.GetMarks get
                ? List.of(new CoreEvent.Marks(get.gameId(), "NIGHT", 1, Map.of("bob", List.of("carol"))))
                : List.of();

        GameMarks marks = service.getMarks(game.id());

        assertThat(core.commands).last().isEqualTo(new CoreCommand.GetMarks("g1"));
        assertThat(marks).isEqualTo(new GameMarks("g1", Phase.NIGHT, 1, Map.of("bob", List.of("carol"))));
    }

    @Test
    void marksQueriesAreAnsweredInOrder() throws Exception {
        GameView game = startGame();
        core.script = command -> List.of();
        try (ExecutorService http = Executors.newFixedThreadPool(2)) {
            Future<GameMarks> first = http.submit(() -> service.getMarks(game.id()));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (core.commandsOf(CoreCommand.GetMarks.class).isEmpty()) {
                assertThat(System.nanoTime()).as("first query sent").isLessThan(deadline);
                Thread.sleep(5);
            }
            Future<GameMarks> second = http.submit(() -> service.getMarks(game.id()));
            while (core.commandsOf(CoreCommand.GetMarks.class).size() < 2) {
                assertThat(System.nanoTime()).as("second query sent").isLessThan(deadline);
                Thread.sleep(5);
            }

            core.push(new CoreEvent.Marks(game.id(), "NIGHT", 1, Map.of()),
                    new CoreEvent.Marks(game.id(), "NIGHT", 1, Map.of("alice", List.of("carol"))));

            assertThat(first.get(1, TimeUnit.SECONDS).marks()).isEmpty();
            assertThat(second.get(1, TimeUnit.SECONDS).marks()).containsKey("alice");
        }
    }

    @Test
    void aMarksQueryRejectedByTheCoreThrowsWithItsReason() {
        GameView game = startGame();
        core.script = command -> command instanceof CoreCommand.GetMarks get
                ? List.of(new CoreEvent.QueryRejected(get.gameId(), "GET_MARKS", "unknown game: g1"))
                : List.of();

        assertThatThrownBy(() -> service.getMarks(game.id()))
                .isInstanceOf(EventRejectedException.class)
                .hasMessage("unknown game: g1");
    }

    @Test
    void theMarksOfAnEndedOrUnknownGameAreNotAsked() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.GameEnded(game.id(), "WEREWOLF", List.of("carol")));
        int sent = core.commands.size();

        assertThatThrownBy(() -> service.getMarks(game.id()))
                .isInstanceOf(EventRejectedException.class).hasMessage("game is over");
        assertThatThrownBy(() -> service.getMarks("nope")).isInstanceOf(GameNotFoundException.class);
        assertThat(core.commands).hasSize(sent);
    }

    // --- Vote ---

    /** Core accepting every vote with {@code VOTE_CAST}. */
    private void coreAcceptsVotes() {
        core.script = command -> command instanceof CoreCommand.UseAbility use && "VOTE".equals(use.ability())
                ? List.of(new CoreEvent.VoteCast(use.gameId(), use.playerId()))
                : List.of();
    }

    @Test
    void aVoteIsAnsweredByVoteCastAndOnlyTheVoterSeesTheTarget() {
        GameView game = startGame();
        coreAcceptsVotes();

        GameView afterVote = service.useAbility(game.id(), "alice", "VOTE", "carol");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.UseAbility("g1", "alice", "VOTE", "carol"));
        assertThat(afterVote.players().getFirst().voted()).isTrue();
        assertThat(afterVote.players().getFirst().votedFor()).isEqualTo("carol");
        assertThat(afterVote.visibleTo("alice").players().getFirst().votedFor()).isEqualTo("carol");
        assertThat(afterVote.visibleTo("bob").players().getFirst().votedFor()).isNull();
        assertThat(afterVote.visibleTo("bob").players().getFirst().voted()).isTrue();
        // Nobody died: a vote is not a kill.
        assertThat(afterVote.players()).allMatch(GameView.PlayerView::alive);
    }

    @Test
    void aNewVoteReplacesThePreviousOne() {
        GameView game = startGame();
        coreAcceptsVotes();

        service.useAbility(game.id(), "alice", "VOTE", "carol");
        GameView afterSecondVote = service.useAbility(game.id(), "alice", "VOTE", "bob");

        assertThat(afterSecondVote.players().getFirst().votedFor()).isEqualTo("bob");
    }

    @Test
    void theEndOfTheDayRevealsTheVotesEliminatesThePlayerAndClearsTheBallots() throws Exception {
        GameView game = startGame();
        coreAcceptsVotes();
        service.useAbility(game.id(), "alice", "VOTE", "carol");
        service.useAbility(game.id(), "bob", "VOTE", "carol");

        core.push(new CoreEvent.VoteResult(game.id(), 1, Map.of("carol", 2), "carol"),
                new CoreEvent.PlayerKilled(game.id(), "carol", null, "VOTE"),
                new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));

        GameView night = service.getGame(game.id());
        assertThat(night.voteResults()).containsExactly(new GameView.VoteResultView(1, Map.of("carol", 2), "carol"));
        GameView.PlayerView carol = night.players().get(2);
        assertThat(carol.alive()).isFalse();
        assertThat(carol.deathCause()).isEqualTo("VOTE");
        assertThat(carol.killedBy()).isNull();
        assertThat(night.players()).noneMatch(GameView.PlayerView::voted);
    }

    @Test
    void theLogTellsWhatTheNarratorAnnouncedInOrder() throws Exception {
        GameView game = startGame();
        Instant start = clock.instant();
        clock.advance(Duration.ofSeconds(60));
        core.push(new CoreEvent.VoteResult(game.id(), 1, Map.of("carol", 2), "carol"),
                new CoreEvent.PlayerKilled(game.id(), "carol", null, "VOTE"),
                new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1),
                new CoreEvent.PlayerKilled(game.id(), "alice", null, "WEREWOLVES"),
                new CoreEvent.PhaseChanged(game.id(), "DAY", 2),
                new CoreEvent.GameEnded(game.id(), "VILLAGER", List.of("bob")));

        List<GameView.LogEntry> log = service.getGame(game.id()).log();

        Instant later = start.plusSeconds(60);
        assertThat(log).containsExactly(
                GameView.LogEntry.of(start, GameView.LogEntry.GAME_STARTED, Phase.DAY, 1),
                GameView.LogEntry.vote(later, Phase.DAY, 1, Map.of("carol", 2), "carol"),
                GameView.LogEntry.death(later, Phase.DAY, 1, "carol", "VOTE", "werewolf", "WEREWOLF"),
                GameView.LogEntry.of(later, GameView.LogEntry.PHASE_CHANGED, Phase.NIGHT, 1),
                // Secret until the corpse is reported: told to the victim and the pack only, without the role.
                GameView.LogEntry.secretDeath(later, Phase.NIGHT, 1, "alice", "WEREWOLVES", Set.of("alice", "carol")),
                GameView.LogEntry.of(later, GameView.LogEntry.PHASE_CHANGED, Phase.DAY, 2),
                GameView.LogEntry.of(later, GameView.LogEntry.VOTE_STARTED, Phase.DAY, 2),
                GameView.LogEntry.end(later, Phase.DAY, 2, "VILLAGER", List.of("bob")));
    }

    @Test
    void aPlayerWhoLeavesDiesInTheirRunningGamesWithTheirRoleAnnounced() {
        GameView game = startGame();

        List<String> left = service.leaveRunningGames("carol");

        assertThat(left).containsExactly(game.id());
        assertThat(core.commands).last().isEqualTo(new CoreCommand.KillPlayer(game.id(), "carol"));
        GameView seenByAlice = service.getGame(game.id()).visibleTo("alice");
        GameView.PlayerView carol = seenByAlice.players().get(2);
        assertThat(carol.alive()).isFalse();
        assertThat(carol.deathCause()).isEqualTo(GameView.LEFT);
        assertThat(carol.role()).isEqualTo("werewolf");
        assertThat(carol.team()).isEqualTo("WEREWOLF");
        assertThat(seenByAlice.log()).last().satisfies(entry -> {
            assertThat(entry.type()).isEqualTo(GameView.LogEntry.PLAYER_DIED);
            assertThat(entry.playerId()).isEqualTo("carol");
            assertThat(entry.cause()).isEqualTo(GameView.LEFT);
            assertThat(entry.role()).isEqualTo("werewolf");
        });
        // Leaving again: dead already, nothing is sent.
        assertThat(service.leaveRunningGames("carol")).isEmpty();
        assertThat(service.leaveRunningGames("nobody")).isEmpty();
    }

    @Test
    void anAdminKillIsNotADepartureButAnnouncesTheRoleToo() {
        GameView game = startGame();

        service.killPlayer(game.id(), "carol");

        GameView.PlayerView carol = service.getGame(game.id()).visibleTo("alice").players().get(2);
        assertThat(carol.deathCause()).isEqualTo("ADMIN");
        assertThat(carol.role()).isEqualTo("werewolf");
    }

    @Test
    void aDepartureRefusedByTheCoreLeavesThePlayerAlive() {
        GameView game = startGame();
        core.script = command -> List.of(new CoreEvent.EventRejected(game.id(), "KILL_PLAYER", "game is over"));

        assertThat(service.leaveRunningGames("carol")).isEmpty();

        assertThat(service.getGame(game.id()).players().get(2).alive()).isTrue();
        // A later admin kill is not taken for the departure.
        coreAcceptsEverything();
        service.killPlayer(game.id(), "carol");
        assertThat(service.getGame(game.id()).players().get(2).deathCause()).isEqualTo("ADMIN");
    }

    @Test
    void anEliminationByVoteDoesNotAnswerAWaitingAdminKill() throws Exception {
        GameView game = startGame();
        core.script = command -> List.of();
        try (ExecutorService http = Executors.newSingleThreadExecutor()) {
            Future<GameView> admin = http.submit(() -> service.killPlayer(game.id(), "carol"));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (core.commandsOf(CoreCommand.KillPlayer.class).isEmpty()) {
                assertThat(System.nanoTime()).as("kill sent").isLessThan(deadline);
                Thread.sleep(5);
            }

            core.push(new CoreEvent.VoteResult(game.id(), 1, Map.of("carol", 2), "carol"),
                    new CoreEvent.PlayerKilled(game.id(), "carol", null, "VOTE"));
            assertThat(admin.isDone()).isFalse();

            core.push(new CoreEvent.EventRejected(game.id(), "KILL_PLAYER", "player is already dead"));
            assertThatThrownBy(() -> admin.get(1, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(EventRejectedException.class);
        }
    }

    @Test
    void aVoteRejectedByTheRefereeThrowsWithTheCoreReason() {
        GameView game = startGame();
        core.script = command -> List.of(new CoreEvent.EventRejected("g1", "USE_ABILITY",
                "VOTE can only be used during the day"));

        assertThatThrownBy(() -> service.useAbility(game.id(), "alice", "VOTE", "carol"))
                .isInstanceOf(EventRejectedException.class)
                .hasMessage("VOTE can only be used during the day");
        assertThat(service.getGame(game.id()).players()).noneMatch(GameView.PlayerView::voted);
    }

    // --- Day and night ---

    @Test
    void theGameStartsOnTheFirstDayAndFollowsThePhaseChanges() throws Exception {
        GameView game = startGame();

        assertThat(game.phase()).isEqualTo(Phase.DAY);
        assertThat(game.day()).isEqualTo(1);
        assertThat(game.phaseDurationSeconds()).isEqualTo(PHASE);
        assertThat(game.phaseEndsAt()).isEqualTo(Instant.parse("2026-12-20T12:01:00Z"));

        clock.advance(Duration.ofSeconds(61));
        core.push(new CoreEvent.PhaseChanged(game.id(), "NIGHT", 1));

        GameView night = service.getGame(game.id());
        assertThat(night.phase()).isEqualTo(Phase.NIGHT);
        assertThat(night.day()).isEqualTo(1);
        assertThat(night.phaseEndsAt()).isEqualTo(Instant.parse("2026-12-20T12:02:01Z"));

        core.push(new CoreEvent.PhaseChanged(game.id(), "DAY", 2));
        assertThat(service.getGame(game.id()).day()).isEqualTo(2);
    }

    @Test
    void anOverGameHasNoNextPhase() throws Exception {
        GameView game = startGame();
        core.push(new CoreEvent.GameEnded(game.id(), "WEREWOLF", List.of("carol")));

        assertThat(service.getGame(game.id()).phaseEndsAt()).isNull();
    }

    @Test
    void anEndedGameIsHandedOverOnceWithTheFateOfEachPlayer() throws Exception {
        List<FinishedGame> finished = new ArrayList<>();
        service.addEndListener(finished::add);
        GameView game = startGame();
        Instant start = clock.instant();
        clock.advance(Duration.ofSeconds(90));
        core.push(new CoreEvent.PlayerKilled(game.id(), "carol", null, "VOTE"),
                new CoreEvent.GameEnded(game.id(), "VILLAGER", List.of("alice", "bob")));

        assertThat(finished).hasSize(1);
        FinishedGame result = finished.getFirst();
        assertThat(result.id()).isEqualTo(game.id());
        assertThat(result.startedAt()).isEqualTo(start);
        assertThat(result.endedAt()).isEqualTo(start.plusSeconds(90));
        assertThat(result.days()).isEqualTo(1);
        assertThat(result.randomCouple()).isFalse();
        assertThat(result.winningTeam()).isEqualTo("VILLAGER");
        assertThat(result.players()).containsExactlyInAnyOrder(
                new FinishedGame.Player("villager", "VILLAGER", "VILLAGER", true, true, null),
                new FinishedGame.Player("villager", "VILLAGER", "VILLAGER", true, true, null),
                new FinishedGame.Player("werewolf", "WEREWOLF", "WEREWOLF", false, false, "VOTE"));
    }

    // --- Roles in play ---

    @Test
    void theRolesInPlayCountTheLivingPlayers() {
        GameView game = startGame();
        assertThat(game.compositionVisible()).isTrue();
        assertThat(game.rolesInPlay()).containsExactly(Map.entry("villager", 2), Map.entry("werewolf", 1));

        GameView afterKill = service.killPlayer(game.id(), "bob");

        assertThat(afterKill.rolesInPlay()).containsExactly(Map.entry("villager", 1), Map.entry("werewolf", 1));
        assertThat(afterKill.visibleTo("alice").rolesInPlay()).isEqualTo(afterKill.rolesInPlay());
    }

    @Test
    void aGameMayHideTheRolesInPlay() {
        coreAcceptsEverything();

        GameView game = service.createGame(MAP, PLAYERS, ROLES, PHASE, 20, "alice", null, false);

        assertThat(game.compositionVisible()).isFalse();
        assertThat(game.visibleTo("alice").rolesInPlay()).isNull();
        // The core is not told: the setting belongs to the backend.
        assertThat(core.commands).contains(new CoreCommand.CreateGame("g1", MAP, PLAYERS, ROLES, PHASE, 20));
    }

    // --- Admin kills ---
    @Test
    void killSendsTheEventAndTheDeadPlayerLeavesTheMap() {
        GameView game = startGame();

        GameView afterKill = service.killPlayer(game.id(), "bob");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.KillPlayer("g1", "bob"));
        assertThat(afterKill.players()).contains(new GameView.PlayerView("bob", "bob", null, "villager", "VILLAGER",
                false, null, null, "ADMIN", false, null));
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
                    : List.of(new CoreEvent.PlayerKilled(kill.gameId(), kill.target(), null));
        };
        try (ExecutorService http = Executors.newFixedThreadPool(2)) {
            Future<GameView> killAlice = http.submit(() -> service.killPlayer(game.id(), "alice"));
            Future<GameView> killCarol = http.submit(() -> service.killPlayer(game.id(), "carol"));

            assertThatThrownBy(() -> killAlice.get(1, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(EventRejectedException.class)
                    .hasMessageContaining("protected tonight");
            assertThat(killCarol.get(1, TimeUnit.SECONDS).players())
                    .contains(new GameView.PlayerView("carol", "carol", null, "werewolf", "WEREWOLF", false, null, null));
        }
    }

    // --- Moves ---

    @Test
    void moveSendsTheEventAndUpdatesThePosition() {
        GameView game = startGame();

        GameView afterMove = service.movePlayer(game.id(), "alice", "well");

        assertThat(core.commands).last().isEqualTo(new CoreCommand.MovePlayer("g1", "alice", "well"));
        assertThat(afterMove.players().getFirst().position()).isEqualTo("well");
        assertThat(service.getGame(game.id()).players().getFirst().position()).isEqualTo("well");
        // The next move is possible 20 s after this one (the core enforces it; the backend only shows it).
        assertThat(afterMove.players().getFirst().nextMoveAt()).isEqualTo(clock.instant().plusSeconds(20));
        assertThat(afterMove.players().get(1).nextMoveAt()).isNull();
    }

    @Test
    void theNextMoveFollowsTheMoveCooldownOfTheGame() {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> List.of(new CoreEvent.GameCreated(create.gameId(), MAP, ROLE_OF,
                    TEAM_OF, Map.of(), Map.of("alice", "barn", "bob", "barn", "carol", "chapel"), "DAY", 1, PHASE,
                    (long) create.moveCooldownSeconds()));
            case CoreCommand.MovePlayer move ->
                    List.of(new CoreEvent.PlayerMoved(move.gameId(), move.playerId(), "barn", move.destination()));
            default -> core.answerMapQuery(command);
        };
        GameView game = service.createGame(MAP, PLAYERS, ROLES, PHASE, 5, "alice", null, true);
        assertThat(core.commands).contains(new CoreCommand.CreateGame("g1", MAP, PLAYERS, ROLES, PHASE, 5));
        assertThat(game.moveCooldownSeconds()).isEqualTo(5);

        GameView afterMove = service.movePlayer(game.id(), "alice", "well");

        Instant next = clock.instant().plusSeconds(5);
        assertThat(afterMove.players().getFirst().nextMoveAt()).isEqualTo(next);
        // Those who saw the player leave see it for as long; the setting itself is public.
        GameView seenByBob = afterMove.visibleTo("bob");
        assertThat(seenByBob.departures()).containsExactly(new GameView.Departure("alice", "barn", "well", next));
        assertThat(seenByBob.moveCooldownSeconds()).isEqualTo(5);
    }

    @Test
    void eachPlayerHasTheSpeedGivenByTheCoreAndMovesLeftForThePhase() throws Exception {
        core.script = command -> command instanceof CoreCommand.CreateGame create
                ? List.of(new CoreEvent.GameCreated(create.gameId(), MAP, ROLE_OF, TEAM_OF,
                        Map.of("alice", 2, "bob", 2, "carol", 2), POSITIONS, "DAY", 1, PHASE))
                : command instanceof CoreCommand.MovePlayer
                        ? List.of(new CoreEvent.PlayerMoved("g1", "alice", "barn", "well"))
                        : core.answerMapQuery(command);
        GameView game = service.createGame(MAP, PLAYERS, ROLES, PHASE, "creator");
        assertThat(game.players()).allSatisfy(player -> {
            assertThat(player.speed()).isEqualTo(2);
            assertThat(player.movesLeft()).isEqualTo(2);
        });

        GameView afterMove = service.movePlayer(game.id(), "alice", "well");
        assertThat(afterMove.players().getFirst().movesLeft()).isEqualTo(1);
        assertThat(afterMove.players().get(1).movesLeft()).isEqualTo(2);

        // A new phase gives every move back.
        core.push(new CoreEvent.PhaseChanged("g1", "NIGHT", 1));
        assertThat(service.getGame("g1").players().getFirst().movesLeft()).isEqualTo(2);
    }

    @Test
    void aRoleWithNightSpeedMovesOneMoreTimeAtNight() throws Exception {
        GameRole werewolf = new GameRole("werewolf", "WEREWOLF", 2, List.of(
                new GameRole.Ability("MARK", "mark", "unlimited"),
                new GameRole.Ability(GameRole.NIGHT_SPEED, "+1 speed at night", "passive", true)));
        GameService withRoles = new GameService(core, maps,
                name -> "werewolf".equals(name) ? Optional.of(werewolf) : Optional.empty(),
                Duration.ofMillis(500), clock, () -> "w" + ids.incrementAndGet());
        core.listen(List.<CoreEventListener>of(maps, withRoles));
        core.script = command -> command instanceof CoreCommand.CreateGame create
                ? List.of(new CoreEvent.GameCreated(create.gameId(), MAP, ROLE_OF, TEAM_OF,
                        Map.of("alice", 2, "bob", 2, "carol", 2), POSITIONS, "DAY", 1, PHASE))
                : core.answerMapQuery(command);
        String id = withRoles.createGame(MAP, PLAYERS, ROLES, PHASE, "creator").id();
        assertThat(withRoles.getGame(id).players().get(2).speed()).isEqualTo(2);

        core.push(new CoreEvent.PhaseChanged(id, "NIGHT", 1));
        GameView night = withRoles.getGame(id);
        assertThat(night.players().get(2).speed()).isEqualTo(3);
        assertThat(night.players().get(2).movesLeft()).isEqualTo(3);
        assertThat(night.players().getFirst().speed()).isEqualTo(2);

        core.push(new CoreEvent.PhaseChanged(id, "DAY", 2));
        assertThat(withRoles.getGame(id).players().get(2).speed()).isEqualTo(2);
    }

    @Test
    void theSpeedIsUnknownFromAnOlderCore() {
        GameView game = startGame();

        assertThat(game.players()).allSatisfy(player -> {
            assertThat(player.speed()).isNull();
            assertThat(player.movesLeft()).isNull();
        });
    }

    @Test
    void everyChangeOfAGameIsAnnounced() throws Exception {
        List<String> changes = new CopyOnWriteArrayList<>();
        service.addChangeListener(changes::add);
        GameView game = startGame();
        assertThat(changes).containsExactly("g1"); // created

        service.movePlayer(game.id(), "alice", "well");
        core.push(new CoreEvent.PhaseChanged("g1", "NIGHT", 1));
        // A mark changes nothing the players see, but the werewolves follow the marks on each change.
        service.useAbility(game.id(), "carol", "MARK", "alice");
        core.push(new CoreEvent.GameEnded("g1", "VILLAGER", List.of("alice")));

        assertThat(changes).containsExactly("g1", "g1", "g1", "g1", "g1");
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
                    new CoreEvent.PlayerKilled(game.id(), "carol", null));

            assertThatThrownBy(() -> move.get(1, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(EventRejectedException.class)
                    .hasMessageContaining("too soon");
            assertThat(kill.get(1, TimeUnit.SECONDS).players())
                    .contains(new GameView.PlayerView("carol", "carol", null, "werewolf", "WEREWOLF", false, null, null));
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
    void theGamesTheCoreNoLongerKnowsAreInterruptedAtTheReconnection() throws Exception {
        startGame();
        startGame();
        core.push(new CoreEvent.GameEnded("g2", "VILLAGER", List.of("alice", "bob")));
        startGame();
        CompletableFuture<Void> asked = new CompletableFuture<>();
        core.script = command -> {
            if (command instanceof CoreCommand.ListGames) {
                asked.complete(null);
            }
            return List.of();
        };

        core.connect();
        asked.get(1, TimeUnit.SECONDS);
        core.push(new CoreEvent.GameList(List.of("g3")));

        assertThat(service.getGame("g1").status()).isEqualTo(GameStatus.INTERRUPTED);
        assertThat(service.getGame("g1").interruptionReason()).contains("no longer runs");
        assertThat(service.getGame("g2").status()).isEqualTo(GameStatus.ENDED);
        assertThat(service.getGame("g3").status()).isEqualTo(GameStatus.RUNNING);
    }

    @Test
    void aGameOverForLongIsForgottenWhenAnotherOneStarts() throws Exception {
        startGame();
        startGame();
        core.push(new CoreEvent.GameEnded("g1", "VILLAGER", List.of("alice", "bob")));
        List<String> changes = new CopyOnWriteArrayList<>();
        service.addChangeListener(changes::add);

        clock.advance(GameService.DEFAULT_RETENTION.minusSeconds(1));
        startGame();
        assertThat(service.findGame("g1")).isPresent();

        clock.advance(Duration.ofSeconds(1));
        startGame();
        assertThat(service.findGame("g1")).isEmpty();
        // Whoever still follows it is told.
        assertThat(changes).contains("g1");
        // A running game is never forgotten.
        assertThat(service.findGame("g2")).isPresent();
    }

    @Test
    void pendingOperationsFailAtOnceWhenTheConnectionIsLost() throws Exception {
        try (ExecutorService http = Executors.newSingleThreadExecutor()) {
            Future<GameView> creation = http.submit(() -> service.createGame(MAP, PLAYERS, ROLES, PHASE, null));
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
        core.push(new CoreEvent.PlayerKilled("ghost", "p1", null),
                new CoreEvent.PlayerMoved("ghost", "p1", "a", "b"),
                new CoreEvent.GameEnded("ghost", "VILLAGER", List.of("p1")),
                new CoreEvent.EventRejected(null, "KILL_PLAYER", "game id is missing"),
                new CoreEvent.Error("malformed message"));

        assertThat(service.listGames()).isEmpty();
    }

    @Test
    void listGamesReturnsMostRecentFirst() {
        coreAcceptsEverything();

        service.createGame(MAP, PLAYERS, ROLES, PHASE, null);
        clock.advance(Duration.ofMinutes(1));
        service.createGame(MAP, PLAYERS, ROLES, PHASE, null);
        clock.advance(Duration.ofMinutes(1));
        service.createGame(MAP, PLAYERS, ROLES, PHASE, null);

        assertThat(service.listGames()).extracting(GameView::id).containsExactly("g3", "g2", "g1");
    }
}
