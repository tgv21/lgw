package com.lgw.backend.lobby;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lgw.backend.auth.DiscordUser;
import com.lgw.backend.core.CoreEventListener;
import com.lgw.backend.core.protocol.CoreCommand;
import com.lgw.backend.core.protocol.CoreEvent;
import com.lgw.backend.game.GameExceptions.GameRejectedException;
import com.lgw.backend.game.GameService;
import com.lgw.backend.game.GameView;
import com.lgw.backend.lobby.LobbyExceptions.LobbyConflictException;
import com.lgw.backend.lobby.LobbyExceptions.LobbyNotFoundException;
import com.lgw.backend.lobby.LobbyExceptions.NotHostException;
import com.lgw.backend.map.MapService;
import com.lgw.backend.role.RoleService;
import com.lgw.backend.testsupport.FakeCore;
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

    private static final DiscordUser ALICE = new DiscordUser("alice", "alice", "Alice", "https://cdn/alice.png", null);
    private static final DiscordUser BOB = new DiscordUser("bob", "bob", "Bob", null, null);
    private static final DiscordUser CAROL = new DiscordUser("carol", "carol", "Carol", null, null);

    private final FakeCore core = new FakeCore();
    private final MapService maps = new MapService(core, Duration.ofMillis(500));
    private final GameService games = new GameService(core, maps, Duration.ofMillis(500));
    private final RoleService roles = new RoleService(core, Duration.ofMillis(500));
    private final AtomicInteger ids = new AtomicInteger();
    private final LobbyService lobbies = new LobbyService(games, maps, roles, PHASE,
            Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC), () -> "l" + ids.incrementAndGet());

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
                lobby.gameId(), "hamlet", List.of("alice", "bob", "carol"), roles(2, 1), PHASE));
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
                lobby.gameId(), "duo", List.of("alice", "bob"), roles(1, 1), 45));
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
