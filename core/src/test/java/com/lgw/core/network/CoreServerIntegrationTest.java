package com.lgw.core.network;

import com.fasterxml.jackson.databind.JsonNode;
import com.lgw.core.application.BackendNotifier;
import com.lgw.core.application.CommandHandler;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.protocol.CoreShutdownMessage;
import com.lgw.core.protocol.MessageCodec;
import com.lgw.core.session.GameManager;
import com.lgw.core.testsupport.Await;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestEngine;
import com.lgw.core.testsupport.TestMaps;
import com.lgw.core.testsupport.TestBackendClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real sockets, real engine: the server as the backend sees it.
 */
class CoreServerIntegrationTest {

    private static final List<String> PLAYERS = List.of("p1", "p2", "p3", "p4", "p5");
    private static final Map<String, Integer> TEAMS = Map.of("VILLAGER", 3, "WEREWOLF", 2);
    private static final MapCatalog MAPS = TestMaps.bundled();

    private GameManager manager;
    private BackendLink link;
    private CoreServer server;
    private MutableClock clock;
    private final List<TestBackendClient> clients = new ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        link = new BackendLink();
        clock = new MutableClock();
        manager = TestEngine.gameManager(MAPS, 11, clock, new BackendNotifier(link));
        server = new CoreServer(0, new MessageCodec(), new CommandHandler(manager, MAPS), link);
        server.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        clients.forEach(TestBackendClient::close);
        server.close();
        manager.shutdown(Duration.ofSeconds(5));
    }

    private TestBackendClient connect() throws IOException {
        TestBackendClient client = TestBackendClient.connect(server.port());
        clients.add(client);
        return client;
    }

    private TestBackendClient connectBackend() throws IOException {
        TestBackendClient client = connect();
        Await.until("backend attached", () -> server.hasBackend() && link.isAttached());
        return client;
    }

    private static List<String> playersOf(JsonNode gameCreated, String team) {
        List<String> players = new ArrayList<>();
        gameCreated.get("assignments").properties().forEach(entry -> {
            if (entry.getValue().asText().equals(team)) {
                players.add(entry.getKey());
            }
        });
        return players;
    }

    @Test
    void listensOnTheRequestedPort() {
        assertTrue(server.port() > 0);
    }

    @Test
    void playsAWholeGame() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.createGame("g1", "village", PLAYERS, TEAMS);
        JsonNode created = backend.receive("GAME_CREATED");
        assertEquals("g1", created.get("gameId").asText());
        assertEquals(5, created.get("assignments").size());
        List<String> villagers = playersOf(created, "VILLAGER");
        List<String> werewolves = playersOf(created, "WEREWOLF");
        assertEquals(3, villagers.size());
        assertEquals(2, werewolves.size());

        backend.killPlayer("g1", villagers.get(0));
        JsonNode killed = backend.receive("PLAYER_KILLED");
        assertEquals("g1", killed.get("gameId").asText());
        assertEquals(villagers.get(0), killed.get("playerId").asText());

        backend.killPlayer("g1", villagers.get(0));
        JsonNode rejected = backend.receive("EVENT_REJECTED");
        assertEquals("KILL_PLAYER", rejected.get("eventType").asText());
        assertEquals("player " + villagers.get(0) + " is already dead", rejected.get("reason").asText());

        backend.killPlayer("g1", werewolves.get(0));
        backend.receive("PLAYER_KILLED");
        backend.killPlayer("g1", werewolves.get(1));
        backend.receive("PLAYER_KILLED");

        JsonNode ended = backend.receive("GAME_ENDED");
        assertEquals("g1", ended.get("gameId").asText());
        assertEquals("VILLAGER", ended.get("winningTeam").asText());
        List<String> winners = new ArrayList<>();
        ended.get("winners").forEach(node -> winners.add(node.asText()));
        assertEquals(villagers, winners);

        Await.until("game thread destroyed", () -> !manager.isRunning(com.lgw.core.domain.GameId.of("g1")));
        assertFalse(Await.threadAlive("game-g1"));
        backend.killPlayer("g1", villagers.get(1));
        assertEquals("unknown game: g1", backend.receive("EVENT_REJECTED").get("reason").asText());
    }

    @Test
    void movesAPlayerOnTheMap() throws Exception {
        TestBackendClient backend = connectBackend();
        backend.createGame("g1", "village", PLAYERS, TEAMS);
        JsonNode created = backend.receive("GAME_CREATED");
        assertEquals("village", created.get("map").asText());
        assertEquals(5, created.get("positions").size());
        String player = "p1";
        String from = created.get("positions").get(player).asText();
        String to = MAPS.find("village").orElseThrow().graph().neighbours(from).iterator().next();

        backend.movePlayer("g1", player, to);

        JsonNode moved = backend.receive("PLAYER_MOVED");
        assertEquals("g1", moved.get("gameId").asText());
        assertEquals(player, moved.get("playerId").asText());
        assertEquals(from, moved.get("from").asText());
        assertEquals(to, moved.get("to").asText());

        backend.movePlayer("g1", player, from);
        JsonNode rejected = backend.receive("EVENT_REJECTED");
        assertEquals("MOVE_PLAYER", rejected.get("eventType").asText());
        assertEquals("player p1 can move again in 5000 ms", rejected.get("reason").asText());

        clock.advance(java.time.Duration.ofSeconds(5));
        backend.movePlayer("g1", player, from);
        assertEquals(from, backend.receive("PLAYER_MOVED").get("to").asText());
    }

    @Test
    void answersMapQueries() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.listMaps();
        JsonNode list = backend.receive("MAP_LIST");
        List<String> names = new ArrayList<>();
        list.get("maps").forEach(map -> names.add(map.get("name").asText()));
        assertEquals(List.of("hamlet", "village"), names);

        backend.getMap("village");
        JsonNode details = backend.receive("MAP_DETAILS");
        assertEquals("village", details.get("name").asText());
        assertEquals(8, details.get("nodes").size());
        assertEquals(8, details.get("spawns").get("8").size());

        backend.getMap("atlantis");
        assertEquals("unknown map: atlantis", backend.receive("MAP_NOT_FOUND").get("reason").asText());
    }

    @Test
    void refusesAnIllegalConfiguration() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.createGame("g1", "village", PLAYERS, Map.of("VILLAGER", 3, "WEREWOLF", 1));

        JsonNode rejected = backend.receive("GAME_REJECTED");
        assertEquals("g1", rejected.get("gameId").asText());
        assertEquals("team composition accounts for 4 players but 5 players were provided",
                rejected.get("reason").asText());
        assertEquals(0, manager.runningGameCount());
    }

    @Test
    void answersMalformedMessagesWithAnErrorAndKeepsTheConnection() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.sendLine("this is not json");
        assertTrue(backend.receive("ERROR").get("reason").asText().startsWith("malformed message"));

        backend.sendLine("{\"type\":\"TELEPORT\"}");
        backend.receive("ERROR");

        backend.createGame("g1", "village", PLAYERS, TEAMS);
        backend.receive("GAME_CREATED");
    }

    @Test
    void ignoresBlankLines() throws Exception {
        TestBackendClient backend = connectBackend();

        backend.sendLine("");
        backend.sendLine("   ");
        backend.createGame("g1", "village", PLAYERS, TEAMS);

        backend.receive("GAME_CREATED");
    }

    @Test
    void acceptsASingleBackend() throws Exception {
        TestBackendClient backend = connectBackend();

        TestBackendClient intruder = connect();

        assertEquals(CoreServer.ALREADY_CONNECTED, intruder.receive("ERROR").get("reason").asText());
        assertTrue(intruder.isClosedByPeer());
        // The legitimate backend is unaffected.
        backend.createGame("g1", "village", PLAYERS, TEAMS);
        backend.receive("GAME_CREATED");
    }

    @Test
    void acceptsANewBackendAfterADisconnection() throws Exception {
        TestBackendClient first = connectBackend();
        first.close();
        Await.until("backend detached", () -> !server.hasBackend() && !link.isAttached());

        TestBackendClient second = connectBackend();

        second.createGame("g1", "village", PLAYERS, TEAMS);
        second.receive("GAME_CREATED");
    }

    @Test
    void gamesKeepRunningWhileNoBackendIsConnected() throws Exception {
        TestBackendClient first = connectBackend();
        first.createGame("g1", "village", PLAYERS, TEAMS);
        first.receive("GAME_CREATED");
        first.close();
        Await.until("backend detached", () -> !server.hasBackend());

        assertTrue(manager.isRunning(com.lgw.core.domain.GameId.of("g1")));

        TestBackendClient second = connectBackend();
        second.killPlayer("g1", "p1");
        second.receive("PLAYER_KILLED");
    }

    @Test
    void routesMessagesOfConcurrentGames() throws Exception {
        TestBackendClient backend = connectBackend();
        int gameCount = 10;
        for (int i = 0; i < gameCount; i++) {
            backend.createGame("game" + i, "village", List.of("a" + i, "b" + i), Map.of("VILLAGER", 1, "WEREWOLF", 1));
        }
        List<String> created = new ArrayList<>();
        for (int i = 0; i < gameCount; i++) {
            created.add(backend.receive("GAME_CREATED").get("gameId").asText());
        }
        assertEquals(gameCount, created.stream().distinct().count());
        assertEquals(gameCount, manager.runningGameCount());

        for (int i = 0; i < gameCount; i++) {
            backend.killPlayer("game" + i, "a" + i);
        }
        int ended = 0;
        for (int i = 0; i < gameCount * 2; i++) {
            if (backend.receive().get("type").asText().equals("GAME_ENDED")) {
                ended++;
            }
        }
        assertEquals(gameCount, ended);
        Await.until("every game finished", () -> manager.runningGameCount() == 0);
    }

    @Test
    void closingTheServerNotifiesThenDisconnectsTheBackend() throws Exception {
        TestBackendClient backend = connectBackend();

        server.close();

        JsonNode shutdown = backend.receive("CORE_SHUTDOWN");
        assertEquals(CoreServer.SHUTDOWN_REASON, shutdown.get("reason").asText());
        assertEquals(0, shutdown.get("interruptedGames").size());
        assertTrue(backend.isClosedByPeer());
        assertThrows(IOException.class, () -> TestBackendClient.connect(server.port()).close());
    }

    @Test
    void sendsTheGivenFarewellAsLastMessage() throws Exception {
        TestBackendClient backend = connectBackend();

        server.close(new CoreShutdownMessage("maintenance", List.of("g1", "g2")));

        JsonNode shutdown = backend.receive("CORE_SHUTDOWN");
        assertEquals("maintenance", shutdown.get("reason").asText());
        assertEquals("g1", shutdown.get("interruptedGames").get(0).asText());
        assertEquals("g2", shutdown.get("interruptedGames").get(1).asText());
        assertTrue(backend.isClosedByPeer());
    }

    @Test
    void closingWithoutBackendDoesNotFail() throws Exception {
        server.close();

        assertFalse(server.hasBackend());
    }

    @Test
    void refusesANullFarewell() {
        assertThrows(NullPointerException.class, () -> server.close(null));
    }

    @Test
    void failsToStartOnABusyPort() throws Exception {
        try (ServerSocket busy = new ServerSocket(0);
             CoreServer other = new CoreServer(busy.getLocalPort(), new MessageCodec(),
                     new CommandHandler(manager, MAPS), new BackendLink())) {
            assertThrows(IOException.class, other::start);
        }
    }

    @Test
    void closeIsIdempotent() throws Exception {
        TestBackendClient backend = connectBackend();

        server.close();
        server.close();

        // A single farewell, then end of stream.
        backend.receive("CORE_SHUTDOWN");
        assertTrue(backend.isClosedByPeer());
    }

    @Test
    void awaitTerminationReturnsOnceClosed() throws Exception {
        Thread waiter = Thread.ofPlatform().start(() -> {
            try {
                server.awaitTermination();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        waiter.join(Duration.ofMillis(100));
        assertTrue(waiter.isAlive(), "must block while the server runs");

        server.close();

        waiter.join(Duration.ofSeconds(5));
        assertFalse(waiter.isAlive());
    }

    @Test
    void cannotAwaitANeverStartedServer() throws IOException {
        try (CoreServer notStarted = new CoreServer(0, new MessageCodec(), new CommandHandler(manager, MAPS),
                new BackendLink())) {
            assertThrows(IllegalStateException.class, notStarted::awaitTermination);
        }
    }

    @Test
    void cannotBeStartedTwice() {
        assertThrows(IllegalStateException.class, server::start);
    }

    @Test
    void rejectsInvalidSettings() {
        MessageCodec codec = new MessageCodec();
        CommandHandler handler = new CommandHandler(manager, MAPS);
        assertThrows(IllegalArgumentException.class, () -> new CoreServer(-1, codec, handler, link));
        assertThrows(IllegalArgumentException.class, () -> new CoreServer(65536, codec, handler, link));
        assertThrows(NullPointerException.class, () -> new CoreServer(0, null, handler, link));
        assertThrows(NullPointerException.class, () -> new CoreServer(0, codec, null, link));
        assertThrows(NullPointerException.class, () -> new CoreServer(0, codec, handler, null));
    }

    @Test
    void reportsNoPortBeforeStart() throws IOException {
        try (CoreServer notStarted = new CoreServer(0, new MessageCodec(), new CommandHandler(manager, MAPS),
                new BackendLink())) {
            assertThrows(IllegalStateException.class, notStarted::port);
        }
    }
}
