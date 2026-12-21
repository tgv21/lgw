package com.lgw.backend.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lgw.backend.auth.CurrentUserArgumentResolver;
import com.lgw.backend.core.CoreSocketClient;
import com.lgw.backend.map.MapService;
import java.io.UnsupportedEncodingException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Whole games through the REST API, against the real core started in its own JVM.
 *
 * <p>Skipped unless the core jar is given:
 * <pre>
 * mvn -f core/pom.xml package -DskipTests
 * mvn -f backend/pom.xml test "-Dlgw.core.jar=../core/target/lgw-core.jar"
 * </pre>
 * Security is off ({@code dev} profile): the game API is what is tested here. Uses the map sets bundled
 * with the core: {@code hamlet} (2–4 players) and {@code village} (2–8 players).
 */
@EnabledIfSystemProperty(named = "lgw.core.jar", matches = ".+")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "dev"})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class GameEndToEndTest {

    private static RealCore core;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private CoreSocketClient coreClient;

    @Autowired
    private MapService mapService;

    private final JsonMapper json = JsonMapper.builder().build();

    @DynamicPropertySource
    static void startCore(DynamicPropertyRegistry registry) throws Exception {
        core = new RealCore(Path.of(System.getProperty("lgw.core.jar")));
        core.start();
        registry.add("lgw.core.port", core::port);
        registry.add("lgw.core.response-timeout", () -> "5s");
        registry.add("lgw.core.reconnect.initial-delay", () -> "100ms");
        registry.add("lgw.core.reconnect.max-delay", () -> "500ms");
    }

    @AfterAll
    static void stopCore() throws InterruptedException {
        if (core != null) {
            core.close();
        }
    }

    @BeforeEach
    void waitForTheConnection() throws InterruptedException {
        waitUntil(coreClient::isConnected, "the backend is connected to the core");
    }

    @Test
    @Order(1)
    void theMapsOfTheCoreAreStoredAndServed() throws Exception {
        waitUntil(mapService::isLoaded, "the maps are loaded at connection");

        mvc.perform(get("/api/maps"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", Matchers.contains("hamlet", "village")))
                .andExpect(jsonPath("$[0].playerCounts", Matchers.contains(2, 3, 4)));

        JsonNode village = getJson("/api/maps/village");
        assertThat(village.get("nodes")).hasSize(8);
        assertThat(village.get("edges")).hasSize(10);
        assertThat(village.get("spawns").get("8")).hasSize(8);

        mvc.perform(get("/api/maps/atlantis")).andExpect(status().isNotFound());
    }

    @Test
    @Order(1)
    void theRolesOfTheCoreAreServed() throws Exception {
        mvc.perform(get("/api/roles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", Matchers.contains("idiot", "villager", "werewolf")))
                .andExpect(jsonPath("$[0].abilities").isEmpty())
                .andExpect(jsonPath("$[1].abilities[0].name").value("VOTE"))
                .andExpect(jsonPath("$[2].baseTeam").value("WEREWOLF"))
                .andExpect(jsonPath("$[2].abilities[0].name").value("MARK"))
                .andExpect(jsonPath("$[2].abilities[0].limit").value("unlimited"));
    }

    @Test
    @Order(2)
    void playsAWholeGameUntilTheVillagersWin() throws Exception {
        // 1. Send the configuration: the core starts the game, gives the roles and places the players.
        JsonNode game = createGame("""
                {"map":"village","players":["alice","bob","carol","dave","erin"],"roles":{"villager":3,"werewolf":2}}
                """);
        String gameId = game.get("id").asString();
        assertThat(game.get("status").asString()).isEqualTo("RUNNING");
        assertThat(game.get("map").asString()).isEqualTo("village");
        List<String> villagers = playersOfTeam(game, "VILLAGER");
        List<String> werewolves = playersOfTeam(game, "WEREWOLF");
        assertThat(villagers).hasSize(3);
        assertThat(werewolves).hasSize(2);
        for (String werewolf : werewolves) {
            assertThat(player(game, werewolf).get("role").asString()).isEqualTo("werewolf");
        }
        assertThat(game.get("phase").asString()).isEqualTo("DAY");
        assertThat(game.get("day").asInt()).isEqualTo(1);
        assertThat(game.get("phaseDurationSeconds").asInt()).isEqualTo(120);
        // Every player starts on a spawn point of the map for 5 players.
        Set<String> spawns = new HashSet<>(strings(getJson("/api/maps/village").get("spawns").get("5")));
        game.get("players").forEach(player -> assertThat(spawns).contains(player.get("position").asString()));

        // 2. The referee refuses what breaks the rules.
        kill(gameId, "nobody").andExpect(status().isConflict());

        // 3. Kill a villager: accepted, the game goes on, the dead player leaves the map.
        kill(gameId, villagers.getFirst())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RUNNING"));
        assertThat(player(getGame(gameId), villagers.getFirst()).get("position").isNull()).isTrue();
        kill(gameId, villagers.getFirst()).andExpect(status().isConflict()); // already dead

        // 4. Kill both werewolves: only the villagers are left, they win.
        kill(gameId, werewolves.get(0)).andExpect(status().isOk());
        kill(gameId, werewolves.get(1)).andExpect(status().isOk());

        JsonNode ended = waitForStatus(gameId, "ENDED");
        assertThat(ended.get("winningTeam").asString()).isEqualTo("VILLAGER");
        assertThat(strings(ended.get("winners"))).containsExactlyInAnyOrderElementsOf(villagers);

        // 5. The game is over: no more events.
        kill(gameId, villagers.get(1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("game is over"));
    }

    @Test
    @Order(3)
    void playersMoveOnTheMapFollowingTheRules() throws Exception {
        JsonNode game = createGame("""
                {"map":"hamlet","players":["anna","ben"],"roles":{"villager":1,"werewolf":1}}
                """);
        String gameId = game.get("id").asString();

        // The game keeps its map: the frontend gets it from the game.
        JsonNode map = getJson("/api/games/" + gameId + "/map");
        assertThat(map).isEqualTo(getJson("/api/maps/hamlet"));

        String start = player(game, "anna").get("position").asString();
        List<String> neighbours = neighbours(map, start);
        String far = placeNames(map).stream()
                .filter(place -> !place.equals(start) && !neighbours.contains(place))
                .findFirst().orElseThrow();

        // Not adjacent: refused, anna stays where she is.
        move(gameId, "anna", far)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").isNotEmpty());
        assertThat(player(getGame(gameId), "anna").get("position").asString()).isEqualTo(start);

        // Adjacent: accepted ("well" is linked to every spawn point of the hamlet and holds 4 players).
        move(gameId, "anna", "well")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players[?(@.id=='anna')].position", Matchers.contains("well")));

        // Moving again right away: refused, a player must wait 5 s between two moves.
        move(gameId, "anna", start).andExpect(status().isConflict());

        // Unknown place, unknown player: refused.
        move(gameId, "ben", "moon").andExpect(status().isConflict());
        move(gameId, "nobody", "well").andExpect(status().isConflict());
    }

    @Test
    @Order(4)
    void werewolvesWinWhenTheyAreTheLastTeamStanding() throws Exception {
        JsonNode game = createGame("""
                {"map":"hamlet","players":["p1","p2","p3"],"roles":{"villager":2,"werewolf":1}}
                """);
        String gameId = game.get("id").asString();

        for (String villager : playersOfTeam(game, "VILLAGER")) {
            kill(gameId, villager).andExpect(status().isOk());
        }

        JsonNode ended = waitForStatus(gameId, "ENDED");
        assertThat(ended.get("winningTeam").asString()).isEqualTo("WEREWOLF");
        assertThat(strings(ended.get("winners"))).containsExactlyElementsOf(playersOfTeam(game, "WEREWOLF"));
    }

    @Test
    @Order(5)
    void theCoreRejectsIllegalConfigurations() throws Exception {
        // Unknown map.
        postGame("""
                {"map":"atlantis","players":["p1","p2"],"roles":{"villager":1,"werewolf":1}}
                """).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("atlantis")));
        // Too many players for the map (hamlet: 2 to 4).
        postGame("""
                {"map":"hamlet","players":["p1","p2","p3","p4","p5"],"roles":{"villager":3,"werewolf":2}}
                """).andExpect(status().isUnprocessableContent());
        // Only one team (the villagers).
        postGame("""
                {"map":"hamlet","players":["p1","p2"],"roles":{"villager":2}}
                """).andExpect(status().isUnprocessableContent());
        // Composition does not match the number of players.
        postGame("""
                {"map":"hamlet","players":["p1","p2","p3"],"roles":{"villager":1,"werewolf":1}}
                """).andExpect(status().isUnprocessableContent());
        // Duplicate player.
        postGame("""
                {"map":"hamlet","players":["p1","p1"],"roles":{"villager":1,"werewolf":1}}
                """).andExpect(status().isUnprocessableContent());
        // Unknown role.
        postGame("""
                {"map":"hamlet","players":["p1","p2"],"roles":{"villager":1,"vampire":1}}
                """).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("vampire")));
        // No map: refused by the backend before asking the core.
        postGame("""
                {"players":["p1","p2"],"roles":{"villager":1,"werewolf":1}}
                """).andExpect(status().isBadRequest());
    }

    @Test
    @Order(6)
    void severalGamesRunAtTheSameTime() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(createGame("""
                    {"map":"village","players":["a","b"],"roles":{"villager":1,"werewolf":1}}
                    """).get("id").asString());
        }
        // In every game, kill the werewolf: each game ends on its own.
        for (String id : ids) {
            JsonNode game = getGame(id);
            kill(id, playersOfTeam(game, "WEREWOLF").getFirst()).andExpect(status().isOk());
        }
        for (String id : ids) {
            assertThat(waitForStatus(id, "ENDED").get("winningTeam").asString()).isEqualTo("VILLAGER");
        }
    }

    @Test
    @Order(6)
    void playersGatherInALobbyThenPlayAsThemselves() throws Exception {
        // 1. Alice creates a lobby, Bob and Carol join; only the host starts.
        JsonNode lobby = asUser(post("/api/lobbies"), "alice", "Alice")
                .contentType(MediaType.APPLICATION_JSON).content("{\"map\":\"hamlet\",\"phaseDurationSeconds\":3}")
                .andReturnJson(status().isCreated());
        String lobbyId = lobby.get("id").asString();
        assertThat(strings(lobby.get("problems"))).isNotEmpty(); // alone
        asUser(post("/api/lobbies/{id}/join", lobbyId), "bob", "Bob").andReturnJson(status().isOk());
        JsonNode ready = asUser(post("/api/lobbies/{id}/join", lobbyId), "carol", "Carol")
                .andReturnJson(status().isOk());
        assertThat(ready.get("problems")).isEmpty();
        assertThat(ready.get("roles").get("werewolf").asInt()).isEqualTo(1);
        asUser(post("/api/lobbies/{id}/start", lobbyId), "bob", "Bob").andReturnJson(status().isForbidden());

        JsonNode started = asUser(post("/api/lobbies/{id}/start", lobbyId), "alice", "Alice")
                .andReturnJson(status().isOk());
        assertThat(started.get("status").asString()).isEqualTo("STARTED");
        String gameId = started.get("gameId").asString();

        // 2. Each player sees their own role and team only, and the names of the others.
        Map<String, String> teams = new java.util.HashMap<>();
        for (String id : List.of("alice", "bob", "carol")) {
            JsonNode game = asUser(get("/api/games/{id}", gameId), id, null).andReturnJson(status().isOk());
            List<String> seen = new ArrayList<>();
            game.get("players").forEach(player -> {
                if (!player.get("team").isNull()) {
                    seen.add(player.get("id").asString());
                }
            });
            assertThat(seen).containsExactly(id);
            teams.put(id, player(game, id).get("team").asString());
            assertThat(player(game, id).get("role").asString())
                    .isEqualTo(teams.get(id).equals("WEREWOLF") ? "werewolf" : "villager");
            assertThat(player(game, "alice").get("name").asString()).isEqualTo("Alice");
        }
        String werewolf = teams.entrySet().stream().filter(e -> e.getValue().equals("WEREWOLF"))
                .map(Map.Entry::getKey).findFirst().orElseThrow();
        List<String> villagers = teams.keySet().stream().filter(id -> !id.equals(werewolf)).sorted().toList();

        // 3. A player moves themselves only (the well is next to every spawn point of the hamlet).
        asUser(post("/api/games/{id}/moves", gameId), "alice", null)
                .contentType(MediaType.APPLICATION_JSON).content("{\"playerId\":\"bob\",\"destination\":\"well\"}")
                .andReturnJson(status().isForbidden());
        JsonNode moved = asUser(post("/api/games/{id}/moves", gameId), "alice", null)
                .contentType(MediaType.APPLICATION_JSON).content("{\"destination\":\"well\"}")
                .andReturnJson(status().isOk());
        assertThat(player(moved, "alice").get("position").asString()).isEqualTo("well");

        // 4. Players kill with their abilities only: the admin kill is refused to them.
        killAs(gameId, werewolf, villagers.get(0)).andReturnJson(status().isForbidden());
        // The werewolf and their prey meet at the well (alice is already there; a first move needs no wait).
        for (String id : List.of(werewolf, villagers.get(0))) {
            if (!id.equals("alice")) {
                asUser(post("/api/games/{id}/moves", gameId), id, null)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"destination\":\"well\"}")
                        .andReturnJson(status().isOk());
            }
        }
        // The game starts by day: no mark yet, and a villager has no such ability.
        assertThat(getGame(gameId).get("phase").asString()).isEqualTo("DAY");
        abilityAs(gameId, villagers.get(0), "MARK", werewolf).andReturnJson(status().isConflict());
        waitForPhase(gameId, "NIGHT");
        // The werewolf marks their prey: nobody dies right away, and a player is marked once.
        JsonNode afterMark = abilityAs(gameId, werewolf, "MARK", villagers.get(0)).andReturnJson(status().isOk());
        assertThat(player(afterMark, villagers.get(0)).get("alive").asBoolean()).isTrue();
        abilityAs(gameId, werewolf, "MARK", villagers.get(0)).andReturnJson(status().isConflict());
        // Only the werewolves see the marks (GET_MARKS), the mark just accepted included.
        JsonNode marks = asUser(get("/api/games/{id}/marks", gameId), werewolf, null).andReturnJson(status().isOk());
        assertThat(marks.get("phase").asString()).isEqualTo("NIGHT");
        assertThat(strings(marks.get("marks").get(villagers.get(0)))).containsExactly(werewolf);
        asUser(get("/api/games/{id}/marks", gameId), villagers.get(1), null).andReturnJson(status().isForbidden());
        // The night ends: the most marked player dies, killed by the werewolves.
        waitForPhase(gameId, "DAY");
        JsonNode morning = getGame(gameId);
        assertThat(player(morning, villagers.get(0)).get("alive").asBoolean()).isFalse();
        assertThat(player(morning, villagers.get(0)).get("deathCause").asString()).isEqualTo("WEREWOLVES");
        assertThat(player(morning, villagers.get(0)).get("killedBy").isNull()).isTrue();
        assertThat(asUser(get("/api/games/{id}/marks", gameId), werewolf, null).andReturnJson(status().isOk())
                .get("marks").isEmpty()).as("the marks are cleared").isTrue();
        abilityAs(gameId, villagers.get(0), "MARK", werewolf).andReturnJson(status().isForbidden()); // dead
        // An administrator (here the dev tools, without logged-in player) kills whatever the phase.
        kill(gameId, werewolf).andExpect(status().isOk());

        // 5. Villagers win; every team is shown once the game is over.
        waitForStatus(gameId, "ENDED");
        JsonNode ended = asUser(get("/api/games/{id}", gameId), villagers.get(1), null).andReturnJson(status().isOk());
        assertThat(ended.get("winningTeam").asString()).isEqualTo("VILLAGER");
        assertThat(player(ended, werewolf).get("team").asString()).isEqualTo("WEREWOLF");

        // 6. The game is over: its lobby is closed and no longer listed.
        JsonNode listed = asUser(get("/api/lobbies"), "alice", null).andReturnJson(status().isOk());
        List<String> lobbyIds = new ArrayList<>();
        listed.forEach(l -> lobbyIds.add(l.get("id").asString()));
        assertThat(lobbyIds).doesNotContain(lobbyId);
    }

    @Test
    @Order(6)
    void theVillageEliminatesTheWerewolfByVoteAtTheEndOfTheDay() throws Exception {
        JsonNode game = createGame("""
                {"map":"hamlet","players":["vic","val","wes"],"roles":{"villager":2,"werewolf":1},"phaseDurationSeconds":3}
                """);
        String gameId = game.get("id").asString();
        String werewolf = playersOfTeam(game, "WEREWOLF").getFirst();
        List<String> villagers = playersOfTeam(game, "VILLAGER");

        // Against oneself: refused by the referee.
        abilityAs(gameId, villagers.get(0), "VOTE", villagers.get(0)).andReturnJson(status().isConflict());
        // Votes are secret: the voter sees their target, the others only see that they voted.
        JsonNode voted = abilityAs(gameId, villagers.get(0), "VOTE", werewolf).andReturnJson(status().isOk());
        assertThat(player(voted, villagers.get(0)).get("votedFor").asString()).isEqualTo(werewolf);
        JsonNode seenByOther = asUser(get("/api/games/{id}", gameId), villagers.get(1), null)
                .andReturnJson(status().isOk());
        assertThat(player(seenByOther, villagers.get(0)).get("voted").asBoolean()).isTrue();
        assertThat(player(seenByOther, villagers.get(0)).get("votedFor").isNull()).isTrue();
        abilityAs(gameId, villagers.get(1), "VOTE", werewolf).andReturnJson(status().isOk());
        abilityAs(gameId, werewolf, "VOTE", villagers.get(0)).andReturnJson(status().isOk());

        // The day ends: the votes are revealed and the werewolf, most voted, is eliminated; the village wins.
        JsonNode ended = waitForStatus(gameId, "ENDED");
        assertThat(ended.get("winningTeam").asString()).isEqualTo("VILLAGER");
        JsonNode result = ended.get("voteResults").get(0);
        assertThat(result.get("day").asInt()).isEqualTo(1);
        assertThat(result.get("votes").get(werewolf).asInt()).isEqualTo(2);
        assertThat(result.get("votes").get(villagers.get(0)).asInt()).isEqualTo(1);
        assertThat(result.get("eliminatedId").asString()).isEqualTo(werewolf);
        assertThat(player(ended, werewolf).get("alive").asBoolean()).isFalse();
        assertThat(player(ended, werewolf).get("deathCause").asString()).isEqualTo("VOTE");
        assertThat(player(ended, werewolf).get("killedBy").isNull()).isTrue();
    }

    @Test
    @Order(6)
    void liveUpdatesFollowTheGameAndTheLobby() throws Exception {
        // A game: its stream sends the state at once, then after each change.
        JsonNode game = createGame("""
                {"map":"hamlet","players":["alice","bob","carol"],"roles":{"villager":2,"werewolf":1}}
                """);
        String gameId = game.get("id").asString();
        MvcResult gameStream = mvc.perform(get("/api/games/{id}/events", gameId).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();
        waitUntil(() -> updates(gameStream) == 1, "the game is sent at once");

        String villager = playersOfTeam(game, "VILLAGER").getFirst();
        kill(gameId, villager).andExpect(status().isOk());
        waitUntil(() -> text(gameStream).contains("\"id\":\"" + villager + "\",\"name\"")
                && updates(gameStream) >= 2, "the kill is pushed");
        kill(gameId, playersOfTeam(game, "WEREWOLF").getFirst()).andExpect(status().isOk());
        waitUntil(() -> text(gameStream).contains("\"status\":\"ENDED\""), "the end is pushed");
        mvc.perform(get("/api/games/nope/events").accept(MediaType.TEXT_EVENT_STREAM)).andExpect(status().isNotFound());

        // The list of lobbies, followed by carol: every lobby created, changed or deleted is pushed.
        MvcResult listStream = asUser(get("/api/lobbies/events"), "carol", null)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .andReturn(request().asyncStarted());
        waitUntil(() -> updates(listStream) == 1, "the list is sent at once");

        // A lobby: members joining are pushed; the stream says when the lobby is deleted.
        String lobbyId = asUser(post("/api/lobbies"), "alice", "Alice")
                .contentType(MediaType.APPLICATION_JSON).content("{\"map\":\"hamlet\"}")
                .andReturnJson(status().isCreated()).get("id").asString();
        MvcResult lobbyStream = asUser(get("/api/lobbies/{id}/events", lobbyId), "alice", null)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .andReturn(request().asyncStarted());
        waitUntil(() -> updates(lobbyStream) == 1, "the lobby is sent at once");
        waitUntil(() -> lastUpdate(listStream).contains(lobbyId), "the new lobby is listed");
        asUser(post("/api/lobbies/{id}/join", lobbyId), "bob", "Bob").andReturnJson(status().isOk());
        waitUntil(() -> text(lobbyStream).contains("\"name\":\"Bob\""), "bob's arrival is pushed");
        asUser(post("/api/lobbies/{id}/leave", lobbyId), "bob", null).andReturnJson(status().isOk());
        asUser(post("/api/lobbies/{id}/leave", lobbyId), "alice", null).andExpect(status().isNoContent());
        waitUntil(() -> text(lobbyStream).contains("event:gone"), "the deletion is pushed");
        waitUntil(() -> !lastUpdate(listStream).contains(lobbyId), "the deleted lobby leaves the list");
    }

    @Test
    @Order(7)
    void survivesACoreCrashAndReconnects() throws Exception {
        core.kill();
        waitUntil(() -> !coreClient.isConnected(), "the backend notices the crash");

        postGame("""
                {"map":"hamlet","players":["a","b"],"roles":{"villager":1,"werewolf":1}}
                """).andExpect(status().isServiceUnavailable());
        // The stored maps are still served while the core is down.
        mvc.perform(get("/api/maps/hamlet")).andExpect(status().isOk());

        core.start();
        waitUntil(coreClient::isConnected, "the backend reconnects to the restarted core");

        createGame("""
                {"map":"hamlet","players":["a","b"],"roles":{"villager":1,"werewolf":1}}
                """);
    }

    // --- Helpers ---

    /** A request sent as a player, with the dev login of the {@code dev} profile. */
    private UserRequest asUser(MockHttpServletRequestBuilder request, String id, String name) {
        request.header(CurrentUserArgumentResolver.DEV_USER_HEADER, id);
        if (name != null) {
            request.header(CurrentUserArgumentResolver.DEV_NAME_HEADER, name);
        }
        return new UserRequest(request);
    }

    private UserRequest killAs(String gameId, String killer, String target) {
        return asUser(post("/api/games/{id}/kills", gameId), killer, null)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("target", target)));
    }

    private UserRequest abilityAs(String gameId, String playerId, String ability, String target) {
        return asUser(post("/api/games/{id}/abilities", gameId), playerId, null)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("ability", ability, "target", target)));
    }

    private final class UserRequest {
        private final MockHttpServletRequestBuilder request;

        UserRequest(MockHttpServletRequestBuilder request) {
            this.request = request;
        }

        UserRequest contentType(MediaType type) {
            request.contentType(type);
            return this;
        }

        UserRequest content(String body) {
            request.content(body);
            return this;
        }

        UserRequest accept(MediaType type) {
            request.accept(type);
            return this;
        }

        MvcResult andReturn(ResultMatcher expected) throws Exception {
            return mvc.perform(request).andExpect(expected).andReturn();
        }

        ResultActions andExpect(ResultMatcher expected) throws Exception {
            return mvc.perform(request).andExpect(expected);
        }

        JsonNode andReturnJson(ResultMatcher expected) throws Exception {
            MvcResult result = mvc.perform(request).andExpect(expected).andReturn();
            String body = result.getResponse().getContentAsString();
            return body.isEmpty() ? null : json.readTree(body);
        }
    }

    private ResultActions postGame(String body) throws Exception {
        return mvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode createGame(String body) throws Exception {
        MvcResult result = postGame(body).andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private ResultActions kill(String gameId, String target) throws Exception {
        return mvc.perform(post("/api/games/{id}/kills", gameId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("target", target))));
    }

    private ResultActions move(String gameId, String playerId, String destination) throws Exception {
        return mvc.perform(post("/api/games/{id}/moves", gameId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("playerId", playerId, "destination", destination))));
    }

    private JsonNode getJson(String path) throws Exception {
        MvcResult result = mvc.perform(get(path)).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode getGame(String gameId) throws Exception {
        return getJson("/api/games/" + gameId);
    }

    /** {@code GAME_ENDED} follows the last kill asynchronously: poll the game until it shows up. */
    private JsonNode waitForStatus(String gameId, String status) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        JsonNode game = getGame(gameId);
        while (!game.get("status").asString().equals(status)) {
            assertThat(System.nanoTime()).as("game %s reaches %s", gameId, status).isLessThan(deadline);
            Thread.sleep(20);
            game = getGame(gameId);
        }
        return game;
    }

    /** Polls the game until the core switched to {@code phase}. */
    private void waitForPhase(String gameId, String phase) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!getGame(gameId).get("phase").asString().equals(phase)) {
            assertThat(System.nanoTime()).as("game %s reaches the %s", gameId, phase).isLessThan(deadline);
            Thread.sleep(20);
        }
    }

    private static JsonNode player(JsonNode game, String id) {
        for (JsonNode player : game.get("players")) {
            if (player.get("id").asString().equals(id)) {
                return player;
            }
        }
        throw new AssertionError("no player " + id + " in " + game);
    }

    private static List<String> playersOfTeam(JsonNode game, String team) {
        List<String> players = new ArrayList<>();
        for (JsonNode player : game.get("players")) {
            if (player.get("team").asString().equals(team)) {
                players.add(player.get("id").asString());
            }
        }
        return players;
    }

    private static List<String> placeNames(JsonNode map) {
        List<String> names = new ArrayList<>();
        map.get("nodes").forEach(node -> names.add(node.get("name").asString()));
        return names;
    }

    private static List<String> neighbours(JsonNode map, String place) {
        List<String> neighbours = new ArrayList<>();
        for (JsonNode edge : map.get("edges")) {
            String a = edge.get(0).asString();
            String b = edge.get(1).asString();
            if (a.equals(place)) {
                neighbours.add(b);
            } else if (b.equals(place)) {
                neighbours.add(a);
            }
        }
        return neighbours;
    }

    private static List<String> strings(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(value -> values.add(value.asString()));
        return values;
    }

    /** What a Server-Sent Events stream received so far. */
    private static String text(MvcResult stream) {
        try {
            return stream.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The last state a stream received. */
    private static String lastUpdate(MvcResult stream) {
        String all = text(stream);
        int last = all.lastIndexOf("event:update");
        return last < 0 ? "" : all.substring(last);
    }

    private static int updates(MvcResult stream) {
        return text(stream).split("event:update", -1).length - 1;
    }

    private static void waitUntil(BooleanSupplier condition, String description) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Timed out waiting until " + description);
            }
            Thread.sleep(20);
        }
    }
}
