package com.lgw.backend.lobby;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.lgw.backend.auth.DiscordUser;
import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import com.lgw.backend.game.GameExceptions.GameNotFoundException;
import com.lgw.backend.game.GameExceptions.InvalidSettingException;
import com.lgw.backend.game.GameExceptions.NotAllowedException;
import com.lgw.backend.game.GameService;
import com.lgw.backend.game.GameView;
import com.lgw.backend.lobby.LobbyExceptions.LobbyConflictException;
import com.lgw.backend.lobby.LobbyExceptions.LobbyNotFoundException;
import com.lgw.backend.lobby.LobbyExceptions.NotHostException;
import com.lgw.backend.map.MapService;
import com.lgw.backend.role.RoleService;
import com.lgw.backend.testsupport.FakeCore;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LobbyServiceTest {

    /** Default duration of a day and of a night. */
    private static final int PHASE = 90;
    private static final int COOLDOWN = 25;
    /** How long a member may have no stream open on the lobby. */
    private static final Duration GRACE = Duration.ofSeconds(20);

    private static final DiscordUser ALICE = new DiscordUser("alice", "alice", "Alice", "https://cdn/alice.png", null);
    private static final DiscordUser BOB = new DiscordUser("bob", "bob", "Bob", null, null);
    private static final DiscordUser CAROL = new DiscordUser("carol", "carol", "Carol", null, null);

    private final FakeCore core = new FakeCore();
    private final MapService maps = new MapService(core, Duration.ofMillis(500));
    private final GameService games = new GameService(core, maps, Duration.ofMillis(500));
    private final RoleService roles = new RoleService(core, Duration.ofMillis(500));
    private final AtomicInteger ids = new AtomicInteger();
    private final LobbyService lobbies = new LobbyService(games, maps, roles, PHASE, COOLDOWN,
            Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC), () -> "l" + ids.incrementAndGet(),
            GRACE, this::later, new CompositionProperties(
                    Map.of("villager", BigDecimal.ONE, "werewolf", BigDecimal.ONE.negate()), BigDecimal.ZERO, BigDecimal.TWO,
                    BigDecimal.ZERO, 5));

    /** A task the service asked to run later: the test runs it with {@link #runDelayed}. */
    private static final class Delayed {
        final Duration delay;
        final Runnable task;
        boolean cancelled;

        Delayed(Duration delay, Runnable task) {
            this.delay = delay;
            this.task = task;
        }
    }

    private final List<Delayed> delayed = new CopyOnWriteArrayList<>();

    private Runnable later(Duration delay, Runnable task) {
        Delayed entry = new Delayed(delay, task);
        delayed.add(entry);
        return () -> entry.cancelled = true;
    }

    /** As if the grace delay elapsed: runs the tasks not cancelled. */
    private void runDelayed() {
        List<Delayed> due = List.copyOf(delayed);
        delayed.clear();
        due.stream().filter(entry -> !entry.cancelled).forEach(entry -> entry.task.run());
    }

    {
        core.listen(List.<CoreEventListener>of(maps, roles, games));
    }

    @AfterEach
    void stopFakeCore() {
        core.close();
    }

    /** Loads the map sets of the fake core, hamlet (2 or 3 players) and duo (2 players), and its roles. */
    private void loadMaps() {
        maps.refresh();
        roles.refresh();
    }

    private static Lobby.Settings settings(String map, Map<String, Integer> roles) {
        return new Lobby.Settings(map, roles, null);
    }

    /** Core accepting every configuration: roles given in the order of the players, everybody at the well. */
    private void coreAcceptsGames() {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> {
                Map<String, String> roleOf = new HashMap<>();
                Map<String, String> teamOf = new HashMap<>();
                Map<String, String> positions = new HashMap<>();
                int next = 0;
                for (Map.Entry<String, Integer> role : create.roles().entrySet()) {
                    for (int i = 0; i < role.getValue(); i++) {
                        String player = create.players().get(next++);
                        roleOf.put(player, role.getKey());
                        teamOf.put(player, role.getKey().toUpperCase());
                        positions.put(player, "well");
                    }
                }
                yield List.of(new CoreEvent.GameCreated(create.gameId(), create.map(), roleOf, teamOf, positions,
                        "DAY", 1, create.phaseDurationSeconds()));
            }
            case CoreCommand.KillPlayer kill ->
                    List.of(new CoreEvent.PlayerKilled(kill.gameId(), kill.target(), null, "ADMIN"));
            default -> core.answerMapQuery(command);
        };
    }

    private static Map<String, Integer> roles(int villagers, int werewolves) {
        Map<String, Integer> roles = new LinkedHashMap<>();
        roles.put("villager", villagers);
        roles.put("werewolf", werewolves);
        return roles;
    }

    // --- Creation, joining, leaving ---

    @Test
    void theCreatorIsTheHostAndTheFirstMember() {
        loadMaps();

        LobbyView lobby = lobbies.create(ALICE, settings("hamlet", null));

        assertThat(lobby.id()).isEqualTo("l1");
        assertThat(lobby.status()).isEqualTo(LobbyStatus.WAITING);
        assertThat(lobby.hostId()).isEqualTo("alice");
        assertThat(lobby.members()).containsExactly(new LobbyView.Member("alice", "Alice", "https://cdn/alice.png"));
        assertThat(lobby.customRoles()).isFalse();
        assertThat(lobby.createdAt()).isEqualTo(Instant.parse("2026-12-20T12:00:00Z"));
        // Alone: not enough players for the map, and a single team.
        assertThat(lobby.problems()).containsExactly(
                "the map hamlet is for 2 to 3 players, there is 1 player",
                "the roles must make at least 2 teams");
        assertThat(lobbies.list()).containsExactly(lobby);
    }

    @Test
    void joiningAddsTheMemberOnceAndTheDefaultRolesFollow() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));

        lobbies.join("l1", BOB);
        LobbyView lobby = lobbies.join("l1", BOB);

        assertThat(lobby.members()).extracting(LobbyView.Member::id).containsExactly("alice", "bob");
        assertThat(lobby.roles()).isEqualTo(roles(1, 1));
        assertThat(lobby.problems()).isEmpty();
    }

    @Test
    void whenTheHostLeavesTheNextMemberBecomesHostAndTheLastOneDeletesTheLobby() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);

        assertThat(lobbies.leave("l1", ALICE)).get().extracting(LobbyView::hostId).isEqualTo("bob");
        assertThat(lobbies.leave("l1", BOB)).isEmpty();
        assertThatThrownBy(() -> lobbies.get("l1")).isInstanceOf(LobbyNotFoundException.class);
    }

    // --- Rematch ---

    private static final Lobby.Settings CHOSEN = new Lobby.Settings("hamlet", roles(1, 1), 75, 12, false, true, null,
            false, false, true);

    /** A game of Alice (host) and Bob with {@link #CHOSEN}, over if {@code over}. */
    private String playAGame(boolean over) throws Exception {
        loadMaps();
        coreAcceptsGames();
        String lobbyId = lobbies.create(ALICE, CHOSEN).id();
        lobbies.join(lobbyId, BOB);
        String gameId = lobbies.start(lobbyId, ALICE).gameId();
        if (over) {
            core.push(new CoreEvent.GameEnded(gameId, "VILLAGER", List.of("alice")));
        }
        return gameId;
    }

    @Test
    void theFirstPlayerWhoWantsARematchHostsALobbyWithTheSameSettingsAndTheOthersJoinIt() throws Exception {
        String gameId = playAGame(true);

        LobbyView lobby = lobbies.rematch(gameId, BOB);

        assertThat(lobby.id()).isEqualTo("l2");
        assertThat(lobby.status()).isEqualTo(LobbyStatus.WAITING);
        assertThat(lobby.hostId()).isEqualTo("bob");
        assertThat(lobby.members()).extracting(LobbyView.Member::id).containsExactly("bob");
        assertThat(lobby.map()).isEqualTo("hamlet");
        assertThat(lobby.roles()).isEqualTo(roles(1, 1));
        assertThat(lobby.phaseDurationSeconds()).isEqualTo(75);
        assertThat(lobby.moveCooldownSeconds()).isEqualTo(12);
        assertThat(lobby.compositionVisible()).isFalse();
        assertThat(lobby.teamsVisible()).isTrue();
        assertThat(lobby.chattySeer()).isTrue();

        assertThat(lobbies.rematch(gameId, ALICE).id()).isEqualTo("l2");
        LobbyView again = lobbies.rematch(gameId, ALICE); // clicked twice
        assertThat(again.members()).extracting(LobbyView.Member::id).containsExactly("bob", "alice");
        assertThat(again.problems()).isEmpty();
        assertThat(lobbies.start("l2", BOB).status()).isEqualTo(LobbyStatus.STARTED);
    }

    @Test
    void aRematchLobbyEverybodyLeftIsReplaced() throws Exception {
        String gameId = playAGame(true);
        lobbies.rematch(gameId, BOB);
        lobbies.leave("l2", BOB);

        assertThat(lobbies.rematch(gameId, ALICE)).extracting(LobbyView::id, LobbyView::hostId)
                .containsExactly("l3", "alice");
    }

    @Test
    void onlyThePlayersOfAGameThatIsOverPlayAgain() throws Exception {
        String running = playAGame(false);
        assertThatThrownBy(() -> lobbies.rematch(running, ALICE)).isInstanceOf(LobbyConflictException.class)
                .hasMessageContaining("not over");

        core.push(new CoreEvent.GameEnded(running, "VILLAGER", List.of("alice")));
        assertThatThrownBy(() -> lobbies.rematch(running, CAROL)).isInstanceOf(NotAllowedException.class);
        assertThatThrownBy(() -> lobbies.rematch("ghost", ALICE)).isInstanceOf(GameNotFoundException.class);
    }

    @Test
    void aRematchNeverAbandonsAnotherRunningGame() throws Exception {
        String first = playAGame(true);
        playAGame(false);

        assertThatThrownBy(() -> lobbies.rematch(first, ALICE)).isInstanceOf(LobbyConflictException.class)
                .hasMessageContaining("alive in another game");
        assertThat(core.commandsOf(CoreCommand.KillPlayer.class)).isEmpty();
    }

    @Test
    void aLatecomerIsToldThatTheRematchStarted() throws Exception {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        lobbies.join("l1", CAROL);
        String gameId = lobbies.start("l1", ALICE).gameId();
        core.push(new CoreEvent.GameEnded(gameId, "VILLAGER", List.of("alice")));
        lobbies.rematch(gameId, ALICE);
        lobbies.rematch(gameId, BOB);
        String next = lobbies.start("l2", ALICE).gameId();

        assertThatThrownBy(() -> lobbies.rematch(gameId, CAROL)).isInstanceOf(LobbyConflictException.class)
                .hasMessage("the game has already started");

        // Once the rematch is over too, the first game may lead to another one.
        core.push(new CoreEvent.GameEnded(next, "VILLAGER", List.of("alice")));
        assertThat(lobbies.rematch(gameId, CAROL).hostId()).isEqualTo("carol");
    }

    // --- Presence: a member who closed the lobby leaves it ---

    @Test
    void aMemberWhoClosedTheLobbyLeavesItAfterTheGraceDelay() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        Runnable bobsTab = lobbies.connect("l1", "bob");

        bobsTab.run(); // tab closed
        assertThat(delayed).singleElement().satisfies(entry -> assertThat(entry.delay).isEqualTo(GRACE));
        assertThat(lobbies.get("l1").members()).extracting(LobbyView.Member::id).containsExactly("alice", "bob");

        runDelayed();
        assertThat(lobbies.get("l1").members()).extracting(LobbyView.Member::id).containsExactly("alice");
    }

    @Test
    void aMemberWhoComesBackInTimeStays() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        lobbies.connect("l1", "bob").run(); // page reloaded: the stream closes…

        lobbies.connect("l1", "bob"); // …and opens again
        runDelayed();

        assertThat(lobbies.get("l1").members()).extracting(LobbyView.Member::id).containsExactly("alice", "bob");
    }

    @Test
    void aMemberStaysWhileAnotherTabHasTheLobbyOpen() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        Runnable first = lobbies.connect("l1", "bob");
        lobbies.connect("l1", "bob");

        first.run();
        first.run(); // closing twice counts once

        assertThat(delayed).isEmpty();
        runDelayed();
        assertThat(lobbies.get("l1").members()).hasSize(2);
    }

    @Test
    void whenTheAbsentHostLeavesAConnectedMemberBecomesHostAndTheLastOneDeletesTheLobby() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        lobbies.join("l1", CAROL);
        Runnable alicesTab = lobbies.connect("l1", "alice");
        lobbies.connect("l1", "carol"); // bob joined through the API only: he stays, but is not followed

        alicesTab.run();
        runDelayed();
        assertThat(lobbies.get("l1").hostId()).isEqualTo("carol");
        assertThat(lobbies.get("l1").members()).extracting(LobbyView.Member::id).containsExactly("bob", "carol");
    }

    @Test
    void theLastAbsentMemberDeletesTheLobby() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        List<String> changes = new CopyOnWriteArrayList<>();
        lobbies.addChangeListener(changes::add);
        lobbies.connect("l1", "alice").run();

        runDelayed();

        assertThatThrownBy(() -> lobbies.get("l1")).isInstanceOf(LobbyNotFoundException.class);
        assertThat(changes).containsExactly("l1");
    }

    @Test
    void absenceDoesNotRemoveAPlayerOnceTheGameStarted() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        Runnable bobsTab = lobbies.connect("l1", "bob");
        bobsTab.run();
        lobbies.start("l1", ALICE); // bob is gone, but the game starts before the grace delay ends

        runDelayed();
        lobbies.connect("l1", "alice").run(); // the members go to the game

        assertThat(delayed).isEmpty();
        assertThat(lobbies.get("l1").members()).hasSize(2);
    }

    @Test
    void aSpectatorClosingTheLobbyChangesNothing() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));

        lobbies.connect("l1", "mallory").run();
        lobbies.connect("ghost", "mallory").run(); // unknown lobby

        assertThat(delayed).isEmpty();
    }

    // --- Handing the lobby over ---

    @Test
    void theHostHandsTheLobbyOverToAnotherMember() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);

        assertThat(lobbies.transferHost("l1", ALICE, "bob").hostId()).isEqualTo("bob");

        // Bob now chooses the settings; Alice no longer does.
        assertThatThrownBy(() -> lobbies.updateSettings("l1", ALICE, settings("duo", null)))
                .isInstanceOf(NotHostException.class);
        assertThat(lobbies.updateSettings("l1", BOB, settings("duo", null)).map()).isEqualTo("duo");
    }

    @Test
    void onlyTheHostHandsTheLobbyOverAndOnlyToAMember() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);

        assertThatThrownBy(() -> lobbies.transferHost("l1", BOB, "bob")).isInstanceOf(NotHostException.class);
        assertThatThrownBy(() -> lobbies.transferHost("l1", ALICE, "mallory"))
                .isInstanceOf(LobbyConflictException.class).hasMessage("mallory is not in the lobby");
        assertThat(lobbies.transferHost("l1", ALICE, "alice").hostId()).isEqualTo("alice");
    }

    @Test
    void defaultRolesHaveOneWerewolfPerFourPlayers() {
        assertThat(LobbyService.defaultRoles(2)).isEqualTo(roles(1, 1));
        assertThat(LobbyService.defaultRoles(5)).isEqualTo(roles(4, 1));
        assertThat(LobbyService.defaultRoles(8)).isEqualTo(roles(6, 2));
    }

    // --- Settings ---

    @Test
    void onlyTheHostChangesTheSettings() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);

        assertThatThrownBy(() -> lobbies.updateSettings("l1", BOB, settings("duo", null))).isInstanceOf(NotHostException.class);

        LobbyView lobby = lobbies.updateSettings("l1", ALICE, settings("duo", roles(2, 1)));
        assertThat(lobby.map()).isEqualTo("duo");
        assertThat(lobby.customRoles()).isTrue();
        assertThat(lobby.problems()).containsExactly("the roles account for 3 players, there are 2");
    }

    @Test
    void unknownMapOrMapsNotLoadedAreProblems() {
        LobbyView notLoaded = lobbies.create(ALICE, settings("hamlet", null));
        assertThat(notLoaded.problems()).contains("the map sets are not loaded yet (is the core up?)");

        loadMaps();
        LobbyView unknown = lobbies.create(BOB, settings("atlantis", null));
        assertThat(unknown.problems()).contains("unknown map atlantis");
    }

    @Test
    void theHostChoosesThePhaseDuration() {
        loadMaps();
        LobbyView lobby = lobbies.create(ALICE, settings("hamlet", null));
        assertThat(lobby.phaseDurationSeconds()).isEqualTo(PHASE);

        lobby = lobbies.updateSettings("l1", ALICE, new Lobby.Settings("hamlet", null, 30));

        assertThat(lobby.phaseDurationSeconds()).isEqualTo(30);
    }

    private static Lobby.Settings timing(Integer phase, Integer cooldown) {
        return new Lobby.Settings("duo", roles(1, 1), phase, cooldown, null);
    }

    @Test
    void theHostChoosesTheMoveCooldownUpToAPhase() {
        loadMaps();
        assertThat(lobbies.create(ALICE, timing(null, null)).moveCooldownSeconds()).isEqualTo(COOLDOWN);

        for (int seconds : new int[] {1, 60}) {
            assertThat(lobbies.updateSettings("l1", ALICE, timing(60, seconds)).moveCooldownSeconds())
                    .isEqualTo(seconds);
        }
        // Without a chosen phase duration, the default one is the maximum.
        assertThat(lobbies.updateSettings("l1", ALICE, timing(null, PHASE)).moveCooldownSeconds()).isEqualTo(PHASE);
    }

    @Test
    void aMoveCooldownOutOfBoundsIsRefusedAndChangesNothing() {
        loadMaps();
        lobbies.create(ALICE, timing(120, 100));

        for (Lobby.Settings refused : List.of(timing(120, 0), timing(120, 121), timing(null, PHASE + 1),
                timing(60, 100))) {
            assertThatThrownBy(() -> lobbies.updateSettings("l1", ALICE, refused))
                    .isInstanceOf(InvalidSettingException.class).hasMessageStartingWith("moveCooldownSeconds must be");
            assertThatThrownBy(() -> lobbies.create(BOB, refused)).isInstanceOf(InvalidSettingException.class);
        }

        assertThat(lobbies.list()).hasSize(1);
        assertThat(lobbies.get("l1").phaseDurationSeconds()).isEqualTo(120);
        assertThat(lobbies.get("l1").moveCooldownSeconds()).isEqualTo(100);
    }

    @Test
    void theGameUsesTheMoveCooldownOfTheLobby() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, timing(60, 7));
        lobbies.join("l1", BOB);

        LobbyView lobby = lobbies.start("l1", ALICE);

        assertThat(core.commandsOf(CoreCommand.CreateGame.class)).containsExactly(new CoreCommand.CreateGame(
                lobby.gameId(), "duo", List.of("alice", "bob"), roles(1, 1), 60, 7));
    }

    @Test
    void unknownRolesOrRolesNotLoadedAreProblems() {
        maps.refresh();
        LobbyView notLoaded = lobbies.create(ALICE, settings("duo", null));
        assertThat(notLoaded.problems()).contains("the roles are not loaded yet (is the core up?)");

        roles.refresh();
        Map<String, Integer> withWitch = roles(0, 1);
        withWitch.put("witch", 0);
        LobbyView unknown = lobbies.create(BOB, settings("duo", withWitch));
        assertThat(unknown.problems()).contains("unknown role witch", "the roles must make at least 2 teams");
    }

    // --- Start ---

    @Test
    void theHostStartsTheGameWithTheMembersAndTheirNames() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        lobbies.join("l1", CAROL);

        LobbyView lobby = lobbies.start("l1", ALICE);

        assertThat(lobby.status()).isEqualTo(LobbyStatus.STARTED);
        assertThat(lobby.gameId()).isNotNull();
        assertThat(core.commandsOf(CoreCommand.CreateGame.class)).containsExactly(new CoreCommand.CreateGame(
                lobby.gameId(), "hamlet", List.of("alice", "bob", "carol"), roles(2, 1), PHASE, COOLDOWN));
        GameView game = games.getGame(lobby.gameId());
        assertThat(game.players()).extracting(GameView.PlayerView::name).containsExactly("Alice", "Bob", "Carol");
        assertThat(game.players()).extracting(GameView.PlayerView::avatarUrl)
                .containsExactly("https://cdn/alice.png", null, null);
        assertThat(game.createdBy()).isEqualTo("alice");
    }

    @Test
    void theGameUsesThePhaseDurationOfTheLobby() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, new Lobby.Settings("duo", roles(1, 1), 45));
        lobbies.join("l1", BOB);

        LobbyView lobby = lobbies.start("l1", ALICE);

        assertThat(core.commandsOf(CoreCommand.CreateGame.class)).containsExactly(new CoreCommand.CreateGame(
                lobby.gameId(), "duo", List.of("alice", "bob"), roles(1, 1), 45, COOLDOWN));
    }

    @Test
    void theHostHidesTheCompositionOfTheGame() {
        loadMaps();
        coreAcceptsGames();
        LobbyView lobby = lobbies.create(ALICE, settings("duo", roles(1, 1)));
        assertThat(lobby.compositionVisible()).isTrue();
        lobbies.join("l1", BOB);

        lobby = lobbies.updateSettings("l1", ALICE, new Lobby.Settings("duo", roles(1, 1), null, null, false));
        assertThat(lobby.compositionVisible()).isFalse();
        LobbyView started = lobbies.start("l1", ALICE);

        GameView game = games.getGame(started.gameId());
        assertThat(game.compositionVisible()).isFalse();
        assertThat(game.visibleTo("alice").rolesInPlay()).isNull();
        // The core does not know this setting.
        assertThat(core.commandsOf(CoreCommand.CreateGame.class)).containsExactly(new CoreCommand.CreateGame(
                started.gameId(), "duo", List.of("alice", "bob"), roles(1, 1), PHASE, COOLDOWN));
    }

    @Test
    void theHostShowsTheTeamsOfAHiddenComposition() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("duo", roles(1, 1)));
        lobbies.join("l1", BOB);

        LobbyView lobby = lobbies.updateSettings("l1", ALICE,
                new Lobby.Settings("duo", roles(1, 1), null, null, false, true));
        assertThat(lobby.visibleTo("bob").roles()).isNull();
        assertThat(lobby.visibleTo("bob").teams()).isEqualTo(Map.of("VILLAGER", 1, "WEREWOLF", 1));
        LobbyView started = lobbies.start("l1", ALICE);

        assertThat(games.getGame(started.gameId()).visibleTo("bob").teamsVisible()).isTrue();
    }

    private static Lobby.Settings drawn(Map<String, Integer> teams) {
        return new Lobby.Settings("duo", null, null, null, true, false, teams);
    }

    @Test
    void theRolesDrawnAtRandomAreHiddenFromTheHostToo() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("duo", null));
        lobbies.join("l1", BOB);

        LobbyView lobby = lobbies.updateSettings("l1", ALICE, drawn(Map.of("VILLAGER", 0, "WEREWOLF", 1, "SOLO", 1)));

        LobbyView host = lobby.visibleTo("alice");
        assertThat(host.problems()).isEmpty();
        assertThat(host.randomRoles()).isTrue();
        assertThat(host.roles()).isNull();
        assertThat(host.compositionVisible()).isFalse();
        assertThat(host.teams()).isEqualTo(Map.of("VILLAGER", 0, "WEREWOLF", 1, "SOLO", 1));

        LobbyView started = lobbies.start("l1", ALICE);

        assertThat(started.visibleTo("alice").roles()).isNull();
        // The only werewolf role of the fake core, and one of its solo roles.
        assertThat(core.commandsOf(CoreCommand.CreateGame.class).getFirst().roles())
                .isIn(Map.of("werewolf", 1, "assassin", 1), Map.of("werewolf", 1, "cupid", 1));
        GameView game = games.getGame(started.gameId()).visibleTo("alice");
        assertThat(game.rolesInPlay()).isNull();
        assertThat(game.teamsInPlay()).isNotNull();
    }

    private static Lobby.Settings balanced(boolean compositionVisible) {
        // The roles and the teams are ignored.
        return new Lobby.Settings("duo", roles(5, 5), null, null, compositionVisible, true, Map.of("SOLO", 9), true, null, null);
    }

    private static Lobby.Settings withCouple(String map, Map<String, Integer> roles, Map<String, Integer> teams) {
        return new Lobby.Settings(map, roles, null, null, null, null, teams, null, true, null);
    }

    @Test
    void aRandomCoupleReplacesTheCupid() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, withCouple("hamlet", roles(1, 1), null));
        assertThat(lobbies.join("l1", BOB).problems()).containsExactly("a random couple needs at least 3 players");
        lobbies.join("l1", CAROL);

        assertThat(lobbies.updateSettings("l1", ALICE,
                withCouple("hamlet", Map.of("villager", 1, "werewolf", 1, "cupid", 1), null)).problems())
                .containsExactly("a random couple cannot be drawn with the role cupid");

        // Drawn roles: the assassin is the only solo role left.
        LobbyView lobby = lobbies.updateSettings("l1", ALICE,
                withCouple("hamlet", null, Map.of("VILLAGER", 1, "WEREWOLF", 1, "SOLO", 1)));
        assertThat(lobby.problems()).isEmpty();
        assertThat(lobby.visibleTo("bob").randomCouple()).isTrue();
        lobbies.start("l1", ALICE);

        CoreCommand.CreateGame sent = core.commandsOf(CoreCommand.CreateGame.class).getFirst();
        assertThat(sent.randomCouple()).isTrue();
        assertThat(sent.roles()).isEqualTo(Map.of("villager", 1, "werewolf", 1, "assassin", 1));
    }

    private static Lobby.Settings withSeers(Map<String, Integer> roles, Map<String, Integer> teams, Boolean chatty) {
        return new Lobby.Settings("hamlet", roles, null, null, null, null, teams, null, null, chatty);
    }

    /** The roles the core receives when a game of 3 players starts with these settings. */
    private Map<String, Integer> startedWith(Lobby.Settings settings) {
        // No villager: a drawn village only has seers.
        core.roles = new CoreEvent.RoleList(List.of(
                new CoreEvent.RoleList.RoleSummary("seer", "VILLAGER", List.of()),
                new CoreEvent.RoleList.RoleSummary("chatty_seer", "VILLAGER", List.of()),
                new CoreEvent.RoleList.RoleSummary("werewolf", "WEREWOLF", List.of())));
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings);
        lobbies.join("l1", BOB);
        lobbies.join("l1", CAROL);
        lobbies.start("l1", ALICE);
        return core.commandsOf(CoreCommand.CreateGame.class).getFirst().roles();
    }

    @Test
    void theSeersAreChattyOnlyWhenTheHostWantsIt() {
        assertThat(startedWith(withSeers(Map.of("seer", 2, "werewolf", 1), null, null)))
                .isEqualTo(Map.of("seer", 2, "werewolf", 1));
    }

    @Test
    void aChosenSeerBecomesChatty() {
        assertThat(startedWith(withSeers(Map.of("seer", 2, "werewolf", 1), null, true)))
                .isEqualTo(Map.of("chatty_seer", 2, "werewolf", 1));
        assertThat(lobbies.get("l1").visibleTo("bob").chattySeer()).isTrue();
    }

    @Test
    void aChattySeerChosenAsARoleIsASeer() {
        assertThat(startedWith(withSeers(Map.of("seer", 1, "chatty_seer", 1, "werewolf", 1), null, false)))
                .isEqualTo(Map.of("seer", 2, "werewolf", 1));
    }

    @Test
    void theDrawnSeersAreNeverChattyUnlessTheHostWantsIt() {
        assertThat(startedWith(withSeers(null, Map.of("VILLAGER", 2, "WEREWOLF", 1), false)))
                .isEqualTo(Map.of("seer", 2, "werewolf", 1));
    }

    @Test
    void theDrawnSeersAreAllChattyWhenTheHostWantsIt() {
        assertThat(startedWith(withSeers(null, Map.of("VILLAGER", 2, "WEREWOLF", 1), true)))
                .isEqualTo(Map.of("chatty_seer", 2, "werewolf", 1));
    }

    @Test
    void aBalancedCompositionIsDrawnAtTheStartWithoutTheHostKnowingItBefore() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, balanced(true));
        assertThat(lobbies.get("l1").problems()).contains("the roles must make at least 2 teams");

        LobbyView host = lobbies.join("l1", BOB).visibleTo("alice");

        assertThat(host.problems()).isEmpty();
        assertThat(host.balancedRoles()).isTrue();
        assertThat(host.randomRoles()).isFalse();
        assertThat(host.customRoles()).isFalse();
        assertThat(host.roles()).isNull();
        assertThat(host.teams()).isNull();

        LobbyView started = lobbies.start("l1", ALICE);

        assertThat(core.commandsOf(CoreCommand.CreateGame.class).getFirst().roles()).isEqualTo(roles(1, 1));
        assertThat(games.getGame(started.gameId()).visibleTo("alice").rolesInPlay()).isNotNull();
    }

    @Test
    void aHiddenBalancedCompositionStaysHiddenFromTheHostDuringTheGame() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, balanced(false));
        lobbies.join("l1", BOB);

        LobbyView started = lobbies.start("l1", ALICE);

        assertThat(started.visibleTo("alice").roles()).isNull();
        assertThat(games.getGame(started.gameId()).visibleTo("alice").rolesInPlay()).isNull();
    }

    @Test
    void theTeamsToDrawMustMatchThePlayers() {
        loadMaps();
        lobbies.create(ALICE, settings("duo", null));
        lobbies.join("l1", BOB);

        assertThat(lobbies.updateSettings("l1", ALICE, drawn(Map.of("VILLAGER", 2, "WEREWOLF", 1))).problems())
                .containsExactly("the teams account for 3 players, there are 2");
        assertThat(lobbies.updateSettings("l1", ALICE, drawn(Map.of("VILLAGER", 2))).problems())
                .containsExactly("the roles must make at least 2 teams");
        assertThat(lobbies.updateSettings("l1", ALICE, drawn(Map.of("VILLAGER", 1, "ALIEN", 1))).problems())
                .contains("unknown team ALIEN");
        assertThat(lobbies.updateSettings("l1", ALICE, drawn(Map.of("VILLAGER", 3, "WEREWOLF", -1))).problems())
                .containsExactly("a team cannot have a negative number of players");
    }

    @Test
    void everySoloPlayerIsASideOfTheirOwn() {
        loadMaps();
        lobbies.create(ALICE, settings("duo", Map.of("assassin", 2)));
        lobbies.join("l1", BOB);
        // Two assassins play against each other: enough to start, as the core counts it.
        assertThat(lobbies.get("l1").problems()).isEmpty();

        lobbies.updateSettings("l1", ALICE, settings("duo", Map.of("assassin", 1, "villager", 1)));
        assertThat(lobbies.get("l1").problems()).isEmpty();

        lobbies.join("l1", CAROL);
        lobbies.updateSettings("l1", ALICE, settings("hamlet", Map.of("villager", 3)));
        assertThat(lobbies.get("l1").problems()).containsExactly("the roles must make at least 2 teams");
    }

    @Test
    void aRoleWithoutPlayerIsLeftOutOfTheConfiguration() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("hamlet", roles(3, 0)));
        lobbies.join("l1", BOB);
        lobbies.join("l1", CAROL);
        assertThat(lobbies.get("l1").problems()).containsExactly("the roles must make at least 2 teams");

        lobbies.updateSettings("l1", ALICE, settings("hamlet", roles(2, 1)));
        LobbyView lobby = lobbies.start("l1", ALICE);

        assertThat(core.commandsOf(CoreCommand.CreateGame.class).getFirst().roles()).isEqualTo(roles(2, 1));
        assertThat(lobby.status()).isEqualTo(LobbyStatus.STARTED);
    }

    @Test
    void aLobbyThatIsNotReadyDoesNotStart() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));

        assertThatThrownBy(() -> lobbies.start("l1", ALICE))
                .isInstanceOf(LobbyConflictException.class)
                .hasMessageStartingWith("the lobby is not ready: the map hamlet is for 2 to 3 players");
        assertThat(core.commandsOf(CoreCommand.CreateGame.class)).isEmpty();
    }

    @Test
    void onlyTheHostStarts() {
        loadMaps();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);

        assertThatThrownBy(() -> lobbies.start("l1", BOB)).isInstanceOf(NotHostException.class);
    }

    @Test
    void membersAreFixedOnceStarted() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        lobbies.start("l1", ALICE);

        assertThatThrownBy(() -> lobbies.join("l1", CAROL)).isInstanceOf(LobbyConflictException.class)
                .hasMessage("the game has already started");
        assertThatThrownBy(() -> lobbies.leave("l1", BOB)).isInstanceOf(LobbyConflictException.class);
        assertThatThrownBy(() -> lobbies.start("l1", ALICE)).isInstanceOf(LobbyConflictException.class);
        assertThat(lobbies.join("l1", BOB).members()).hasSize(2);
    }

    // --- Change announcements ---

    @Test
    void everyChangeOfALobbyIsAnnouncedUntilItsGameIsOver() throws Exception {
        loadMaps();
        coreAcceptsGames();
        List<String> changes = new CopyOnWriteArrayList<>();
        lobbies.addChangeListener(changes::add);
        lobbies.create(ALICE, settings("hamlet", null));

        lobbies.join("l1", BOB);
        lobbies.join("l1", BOB); // already in: nothing changes
        lobbies.updateSettings("l1", ALICE, settings("hamlet", roles(1, 1)));
        LobbyView started = lobbies.start("l1", ALICE);
        assertThat(changes).containsExactly("l1", "l1", "l1", "l1", "l1"); // created, join, settings, starting, started

        core.push(new CoreEvent.GameEnded(started.gameId(), "VILLAGER", List.of("alice")));
        assertThat(changes).hasSize(6); // its game is over: the lobby closes
    }

    @Test
    void theDeletionOfALobbyIsAnnounced() {
        loadMaps();
        List<String> changes = new CopyOnWriteArrayList<>();
        lobbies.addChangeListener(changes::add);
        lobbies.create(ALICE, settings("hamlet", null));

        lobbies.leave("l1", ALICE);

        assertThat(changes).isNotEmpty().allMatch("l1"::equals);
        assertThatThrownBy(() -> lobbies.get("l1")).isInstanceOf(LobbyNotFoundException.class);
    }

    // --- End of the game ---

    @Test
    void theLobbyClosesAndLeavesTheListOnceItsGameIsOver() throws Exception {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        LobbyView started = lobbies.start("l1", ALICE);
        lobbies.create(CAROL, settings("duo", null));
        assertThat(lobbies.list()).extracting(LobbyView::id).containsExactlyInAnyOrder("l1", "l2");

        core.push(new CoreEvent.GameEnded(started.gameId(), "VILLAGER", List.of("alice")));

        assertThat(lobbies.list()).extracting(LobbyView::id).containsExactly("l2");
        // Forgotten once out of the list; the game itself stays readable.
        assertThatThrownBy(() -> lobbies.get("l1")).isInstanceOf(LobbyNotFoundException.class);
        assertThat(games.getGame(started.gameId()).winningTeam()).isEqualTo("VILLAGER");
    }

    @Test
    void anInterruptedGameClosesItsLobbyToo() throws Exception {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        LobbyView started = lobbies.start("l1", ALICE);

        core.push(new CoreEvent.CoreShutdown("maintenance", List.of(started.gameId())));

        LobbyView closed = lobbies.get("l1");
        assertThat(closed.status()).isEqualTo(LobbyStatus.CLOSED);
        assertThat(closed.gameId()).isEqualTo(started.gameId());
        assertThatThrownBy(() -> lobbies.join("l1", CAROL)).isInstanceOf(LobbyConflictException.class)
                .hasMessage("the game is over");
        assertThat(lobbies.list()).isEmpty();
    }

    @Test
    void aRunningGameKeepsItsLobbyListed() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        lobbies.start("l1", ALICE);

        assertThat(lobbies.list()).extracting(LobbyView::status).containsExactly(LobbyStatus.STARTED);
    }

    // --- Leaving a game for another lobby ---

    @Test
    void joiningAnotherLobbyKillsThePlayerInTheGameTheyLeftAndAnnouncesTheirRole() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);
        lobbies.join("l1", CAROL);
        String gameId = lobbies.start("l1", ALICE).gameId();
        lobbies.create(ALICE, settings("duo", null)); // l2: alice leaves the game

        lobbies.join("l2", BOB); // bob leaves it too

        assertThat(core.commandsOf(CoreCommand.KillPlayer.class)).containsExactly(
                new CoreCommand.KillPlayer(gameId, "alice"), new CoreCommand.KillPlayer(gameId, "bob"));
        GameView seenByCarol = games.getGame(gameId).visibleTo("carol");
        GameView.PlayerView bob = seenByCarol.players().get(1);
        assertThat(bob.alive()).isFalse();
        assertThat(bob.deathCause()).isEqualTo(GameView.LEFT);
        assertThat(bob.role()).isEqualTo("villager"); // announced to everybody
        assertThat(seenByCarol.log()).filteredOn(entry -> GameView.LogEntry.PLAYER_DIED.equals(entry.type()))
                .extracting(GameView.LogEntry::playerId, GameView.LogEntry::cause, GameView.LogEntry::role)
                .containsExactly(tuple("alice", GameView.LEFT, "villager"), tuple("bob", GameView.LEFT, "villager"));
    }

    @Test
    void openingTheLobbyOfTheirOwnGameOrJoiningAgainDoesNotKillThePlayer() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("duo", null));
        lobbies.join("l1", BOB);
        String gameId = lobbies.start("l1", ALICE).gameId();

        lobbies.get("l1");
        lobbies.connect("l1", "bob").run();

        assertThat(core.commandsOf(CoreCommand.KillPlayer.class)).isEmpty();
        assertThat(games.getGame(gameId).players()).allMatch(GameView.PlayerView::alive);
    }

    @Test
    void aPlayerStillJoinsWhenTheCoreRefusesTheirDeath() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, settings("duo", null));
        lobbies.join("l1", BOB);
        String gameId = lobbies.start("l1", ALICE).gameId();
        core.script = command -> command instanceof CoreCommand.KillPlayer kill
                ? List.of(new CoreEvent.EventRejected(kill.gameId(), "KILL_PLAYER", "game is over"))
                : core.answerMapQuery(command);

        LobbyView lobby = lobbies.create(BOB, settings("duo", null));

        assertThat(lobby.members()).extracting(LobbyView.Member::id).containsExactly("bob");
        assertThat(games.getGame(gameId).players().get(1).alive()).isTrue();
    }

    @Test
    void aConfigurationRejectedByTheCoreLeavesTheLobbyWaiting() {
        loadMaps();
        core.script = command -> command instanceof CoreCommand.CreateGame create
                ? List.of(new CoreEvent.GameRejected(create.gameId(), "no spawn points"))
                : core.answerMapQuery(command);
        lobbies.create(ALICE, settings("hamlet", null));
        lobbies.join("l1", BOB);

        assertThatThrownBy(() -> lobbies.start("l1", ALICE))
                .isInstanceOf(GameRejectedException.class).hasMessage("no spawn points");
        assertThat(lobbies.get("l1").status()).isEqualTo(LobbyStatus.WAITING);
        assertThat(lobbies.join("l1", CAROL).members()).hasSize(3);
    }
}
