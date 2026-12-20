package com.lgw.backend.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lgw.backend.core.CoreSocketClient;
import com.lgw.backend.map.MapService;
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
    @Order(2)
    void playsAWholeGameUntilTheVillagersWin() throws Exception {
        // 1. Send the configuration: the core starts the game, gives the teams and places the players.
        JsonNode game = createGame("""
                {"map":"village","players":["alice","bob","carol","dave","erin"],"teams":{"VILLAGER":3,"WEREWOLF":2}}
                """);
        String gameId = game.get("id").asString();
        assertThat(game.get("status").asString()).isEqualTo("RUNNING");
        assertThat(game.get("map").asString()).isEqualTo("village");
        List<String> villagers = playersOfTeam(game, "VILLAGER");
        List<String> werewolves = playersOfTeam(game, "WEREWOLF");
        assertThat(villagers).hasSize(3);
        assertThat(werewolves).hasSize(2);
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
                {"map":"hamlet","players":["anna","ben"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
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
                {"map":"hamlet","players":["p1","p2","p3"],"teams":{"VILLAGER":2,"WEREWOLF":1}}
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
                {"map":"atlantis","players":["p1","p2"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("atlantis")));
        // Too many players for the map (hamlet: 2 to 4).
        postGame("""
                {"map":"hamlet","players":["p1","p2","p3","p4","p5"],"teams":{"VILLAGER":3,"WEREWOLF":2}}
                """).andExpect(status().isUnprocessableContent());
        // Only one team.
        postGame("""
                {"map":"hamlet","players":["p1","p2"],"teams":{"VILLAGER":2}}
                """).andExpect(status().isUnprocessableContent());
        // Composition does not match the number of players.
        postGame("""
                {"map":"hamlet","players":["p1","p2","p3"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """).andExpect(status().isUnprocessableContent());
        // Duplicate player.
        postGame("""
                {"map":"hamlet","players":["p1","p1"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """).andExpect(status().isUnprocessableContent());
        // Unknown team.
        postGame("""
                {"map":"hamlet","players":["p1","p2"],"teams":{"VILLAGER":1,"VAMPIRE":1}}
                """).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("VAMPIRE")));
        // No map: refused by the backend before asking the core.
        postGame("""
                {"players":["p1","p2"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """).andExpect(status().isBadRequest());
    }

    @Test
    @Order(6)
    void severalGamesRunAtTheSameTime() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(createGame("""
                    {"map":"village","players":["a","b"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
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
    @Order(7)
    void survivesACoreCrashAndReconnects() throws Exception {
        core.kill();
        waitUntil(() -> !coreClient.isConnected(), "the backend notices the crash");

        postGame("""
                {"map":"hamlet","players":["a","b"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """).andExpect(status().isServiceUnavailable());
        // The stored maps are still served while the core is down.
        mvc.perform(get("/api/maps/hamlet")).andExpect(status().isOk());

        core.start();
        waitUntil(coreClient::isConnected, "the backend reconnects to the restarted core");

        createGame("""
                {"map":"hamlet","players":["a","b"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """);
    }

    // --- Helpers ---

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
