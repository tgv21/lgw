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
import com.lgw.backend.testsupport.FakeCore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LobbyServiceTest {

    private static final DiscordUser ALICE = new DiscordUser("alice", "alice", "Alice", "https://cdn/alice.png", null);
    private static final DiscordUser BOB = new DiscordUser("bob", "bob", "Bob", null, null);
    private static final DiscordUser CAROL = new DiscordUser("carol", "carol", "Carol", null, null);

    private final FakeCore core = new FakeCore();
    private final MapService maps = new MapService(core, Duration.ofMillis(500));
    private final GameService games = new GameService(core, maps, Duration.ofMillis(500));
    private final AtomicInteger ids = new AtomicInteger();
    private final LobbyService lobbies = new LobbyService(games, maps,
            Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC), () -> "l" + ids.incrementAndGet());

    {
        core.listen(List.<CoreEventListener>of(maps, games));
    }

    @AfterEach
    void stopFakeCore() {
        core.close();
    }

    /** Loads the map sets of the fake core: hamlet (2 or 3 players) and duo (2 players). */
    private void loadMaps() {
        maps.refresh();
    }

    /** Core accepting every configuration: teams given in the order of the players, everybody at the well. */
    private void coreAcceptsGames() {
        core.script = command -> switch (command) {
            case CoreCommand.CreateGame create -> {
                Map<String, String> assignments = new HashMap<>();
                Map<String, String> positions = new HashMap<>();
                int next = 0;
                for (Map.Entry<String, Integer> team : create.teams().entrySet()) {
                    for (int i = 0; i < team.getValue(); i++) {
                        String player = create.players().get(next++);
                        assignments.put(player, team.getKey());
                        positions.put(player, "well");
                    }
                }
                yield List.of(new CoreEvent.GameCreated(create.gameId(), create.map(), assignments, positions));
            }
            default -> core.answerMapQuery(command);
        };
    }

    private static Map<String, Integer> teams(int villagers, int werewolves) {
        Map<String, Integer> teams = new LinkedHashMap<>();
        teams.put("VILLAGER", villagers);
        teams.put("WEREWOLF", werewolves);
        return teams;
    }

    // --- Creation, joining, leaving ---

    @Test
    void theCreatorIsTheHostAndTheFirstMember() {
        loadMaps();

        LobbyView lobby = lobbies.create(ALICE, "hamlet", null);

        assertThat(lobby.id()).isEqualTo("l1");
        assertThat(lobby.status()).isEqualTo(LobbyStatus.WAITING);
        assertThat(lobby.hostId()).isEqualTo("alice");
        assertThat(lobby.members()).containsExactly(new LobbyView.Member("alice", "Alice", "https://cdn/alice.png"));
        assertThat(lobby.customTeams()).isFalse();
        assertThat(lobby.createdAt()).isEqualTo(Instant.parse("2026-12-20T12:00:00Z"));
        // Alone: not enough players for the map, and a single team.
        assertThat(lobby.problems()).containsExactly(
                "the map hamlet is for 2 to 3 players, there is 1 player",
                "at least 2 teams must have players");
        assertThat(lobbies.list()).containsExactly(lobby);
    }

    @Test
    void joiningAddsTheMemberOnceAndTheDefaultTeamsFollow() {
        loadMaps();
        lobbies.create(ALICE, "hamlet", null);

        lobbies.join("l1", BOB);
        LobbyView lobby = lobbies.join("l1", BOB);

        assertThat(lobby.members()).extracting(LobbyView.Member::id).containsExactly("alice", "bob");
        assertThat(lobby.teams()).isEqualTo(teams(1, 1));
        assertThat(lobby.problems()).isEmpty();
    }

    @Test
    void whenTheHostLeavesTheNextMemberBecomesHostAndTheLastOneDeletesTheLobby() {
        loadMaps();
        lobbies.create(ALICE, "hamlet", null);
        lobbies.join("l1", BOB);

        assertThat(lobbies.leave("l1", ALICE)).get().extracting(LobbyView::hostId).isEqualTo("bob");
        assertThat(lobbies.leave("l1", BOB)).isEmpty();
        assertThatThrownBy(() -> lobbies.get("l1")).isInstanceOf(LobbyNotFoundException.class);
    }

    @Test
    void defaultTeamsHaveOneWerewolfPerFourPlayers() {
        assertThat(LobbyService.defaultTeams(2)).isEqualTo(teams(1, 1));
        assertThat(LobbyService.defaultTeams(5)).isEqualTo(teams(4, 1));
        assertThat(LobbyService.defaultTeams(8)).isEqualTo(teams(6, 2));
    }

    // --- Settings ---

    @Test
    void onlyTheHostChangesTheSettings() {
        loadMaps();
        lobbies.create(ALICE, "hamlet", null);
        lobbies.join("l1", BOB);

        assertThatThrownBy(() -> lobbies.updateSettings("l1", BOB, "duo", null)).isInstanceOf(NotHostException.class);

        LobbyView lobby = lobbies.updateSettings("l1", ALICE, "duo", teams(2, 1));
        assertThat(lobby.map()).isEqualTo("duo");
        assertThat(lobby.customTeams()).isTrue();
        assertThat(lobby.problems()).containsExactly("the teams account for 3 players, there are 2");
    }

    @Test
    void unknownMapOrMapsNotLoadedAreProblems() {
        LobbyView notLoaded = lobbies.create(ALICE, "hamlet", null);
        assertThat(notLoaded.problems()).contains("the map sets are not loaded yet (is the core up?)");

        loadMaps();
        LobbyView unknown = lobbies.create(BOB, "atlantis", null);
        assertThat(unknown.problems()).contains("unknown map atlantis");
    }

    // --- Start ---

    @Test
    void theHostStartsTheGameWithTheMembersAndTheirNames() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, "hamlet", null);
        lobbies.join("l1", BOB);
        lobbies.join("l1", CAROL);

        LobbyView lobby = lobbies.start("l1", ALICE);

        assertThat(lobby.status()).isEqualTo(LobbyStatus.STARTED);
        assertThat(lobby.gameId()).isNotNull();
        assertThat(core.commandsOf(CoreCommand.CreateGame.class)).containsExactly(new CoreCommand.CreateGame(
                lobby.gameId(), "hamlet", List.of("alice", "bob", "carol"), teams(2, 1)));
        GameView game = games.getGame(lobby.gameId());
        assertThat(game.players()).extracting(GameView.PlayerView::name).containsExactly("Alice", "Bob", "Carol");
        assertThat(game.players()).extracting(GameView.PlayerView::avatarUrl)
                .containsExactly("https://cdn/alice.png", null, null);
        assertThat(game.createdBy()).isEqualTo("alice");
    }

    @Test
    void aLobbyThatIsNotReadyDoesNotStart() {
        loadMaps();
        lobbies.create(ALICE, "hamlet", null);

        assertThatThrownBy(() -> lobbies.start("l1", ALICE))
                .isInstanceOf(LobbyConflictException.class)
                .hasMessageStartingWith("the lobby is not ready: the map hamlet is for 2 to 3 players");
        assertThat(core.commandsOf(CoreCommand.CreateGame.class)).isEmpty();
    }

    @Test
    void onlyTheHostStarts() {
        loadMaps();
        lobbies.create(ALICE, "hamlet", null);
        lobbies.join("l1", BOB);

        assertThatThrownBy(() -> lobbies.start("l1", BOB)).isInstanceOf(NotHostException.class);
    }

    @Test
    void membersAreFixedOnceStarted() {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, "hamlet", null);
        lobbies.join("l1", BOB);
        lobbies.start("l1", ALICE);

        assertThatThrownBy(() -> lobbies.join("l1", CAROL)).isInstanceOf(LobbyConflictException.class)
                .hasMessage("the game has already started");
        assertThatThrownBy(() -> lobbies.leave("l1", BOB)).isInstanceOf(LobbyConflictException.class);
        assertThatThrownBy(() -> lobbies.start("l1", ALICE)).isInstanceOf(LobbyConflictException.class);
        assertThat(lobbies.join("l1", BOB).members()).hasSize(2);
    }

    // --- End of the game ---

    @Test
    void theLobbyClosesAndLeavesTheListOnceItsGameIsOver() throws Exception {
        loadMaps();
        coreAcceptsGames();
        lobbies.create(ALICE, "hamlet", null);
        lobbies.join("l1", BOB);
        LobbyView started = lobbies.start("l1", ALICE);
        lobbies.create(CAROL, "duo", null);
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
        lobbies.create(ALICE, "hamlet", null);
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
        lobbies.create(ALICE, "hamlet", null);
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
        lobbies.create(ALICE, "hamlet", null);
        lobbies.join("l1", BOB);

        assertThatThrownBy(() -> lobbies.start("l1", ALICE))
                .isInstanceOf(GameRejectedException.class).hasMessage("no spawn points");
        assertThat(lobbies.get("l1").status()).isEqualTo(LobbyStatus.WAITING);
        assertThat(lobbies.join("l1", CAROL).members()).hasSize(3);
    }
}
