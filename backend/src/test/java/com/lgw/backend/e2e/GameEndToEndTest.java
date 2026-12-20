package com.lgw.backend.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lgw.backend.core.CoreSocketClient;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Whole games through the REST API, against the real core started in its own JVM.
 *
 * <p>Skipped unless the core jar is given:
 * <pre>
 * mvn -f core/pom.xml package -DskipTests
 * mvn -f backend/pom.xml test -Dlgw.core.jar=../core/target/lgw-core.jar
 * </pre>
 * Security is off ({@code dev} profile): the game API is what is tested here.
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
    void playsAWholeGameUntilTheVillagersWin() throws Exception {
        // 1. Send the configuration: the core starts the game and gives the teams.
        JsonNode game = createGame("""
                {"players":["alice","bob","carol","dave","erin"],"teams":{"VILLAGER":3,"WEREWOLF":2}}
                """);
        String gameId = game.get("id").asString();
        assertThat(game.get("status").asString()).isEqualTo("RUNNING");
        List<String> villagers = playersOfTeam(game, "VILLAGER");
        List<String> werewolves = playersOfTeam(game, "WEREWOLF");
        assertThat(villagers).hasSize(3);
        assertThat(werewolves).hasSize(2);

        // 2. The referee refuses what breaks the rules.
        kill(gameId, "nobody")
                .andExpect(status().isConflict());

        // 3. Kill a villager: accepted, the game goes on.
        kill(gameId, villagers.getFirst())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RUNNING"));
        kill(gameId, villagers.getFirst())
                .andExpect(status().isConflict()); // already dead

        // 4. Kill both werewolves: only the villagers are left, they win.
        kill(gameId, werewolves.get(0)).andExpect(status().isOk());
        kill(gameId, werewolves.get(1)).andExpect(status().isOk());

        JsonNode ended = waitForStatus(gameId, "ENDED");
        assertThat(ended.get("winningTeam").asString()).isEqualTo("VILLAGER");
        assertThat(strings(ended.get("winners"))).containsExactlyInAnyOrderElementsOf(villagers);
        for (JsonNode player : ended.get("players")) {
            boolean werewolf = player.get("team").asString().equals("WEREWOLF");
            boolean firstVictim = player.get("id").asString().equals(villagers.getFirst());
            assertThat(player.get("alive").asBoolean()).isEqualTo(!werewolf && !firstVictim);
        }

        // 5. The game is over: no more events.
        kill(gameId, villagers.get(1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("game is over"));
    }

    @Test
    @Order(2)
    void werewolvesWinWhenTheyAreTheLastTeamStanding() throws Exception {
        JsonNode game = createGame("""
                {"players":["p1","p2","p3"],"teams":{"VILLAGER":2,"WEREWOLF":1}}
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
    @Order(3)
    void theCoreRejectsIllegalConfigurations() throws Exception {
        // Only one team.
        postGame("""
                {"players":["p1","p2"],"teams":{"VILLAGER":2}}
                """).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").isNotEmpty());
        // Composition does not match the number of players.
        postGame("""
                {"players":["p1","p2","p3"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """).andExpect(status().isUnprocessableContent());
        // Duplicate player.
        postGame("""
                {"players":["p1","p1"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """).andExpect(status().isUnprocessableContent());
        // Unknown team.
        postGame("""
                {"players":["p1","p2"],"teams":{"VILLAGER":1,"VAMPIRE":1}}
                """).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("VAMPIRE")));
    }

    @Test
    @Order(4)
    void severalGamesRunAtTheSameTime() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(createGame("""
                    {"players":["a","b"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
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
    @Order(5)
    void survivesACoreCrashAndReconnects() throws Exception {
        core.kill();
        waitUntil(() -> !coreClient.isConnected(), "the backend notices the crash");

        postGame("""
                {"players":["a","b"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """).andExpect(status().isServiceUnavailable());

        core.start();
        waitUntil(coreClient::isConnected, "the backend reconnects to the restarted core");

        createGame("""
                {"players":["a","b"],"teams":{"VILLAGER":1,"WEREWOLF":1}}
                """);
    }

    // --- Helpers ---

    private org.springframework.test.web.servlet.ResultActions postGame(String body) throws Exception {
        return mvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode createGame(String body) throws Exception {
        MvcResult result = postGame(body).andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private org.springframework.test.web.servlet.ResultActions kill(String gameId, String target) throws Exception {
        return mvc.perform(post("/api/games/{id}/kills", gameId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("target", target))));
    }

    private JsonNode getGame(String gameId) throws Exception {
        MvcResult result = mvc.perform(get("/api/games/{id}", gameId)).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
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

    private static List<String> playersOfTeam(JsonNode game, String team) {
        List<String> players = new ArrayList<>();
        for (JsonNode player : game.get("players")) {
            if (player.get("team").asString().equals(team)) {
                players.add(player.get("id").asString());
            }
        }
        return players;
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
