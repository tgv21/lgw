package com.lgw.core.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageCodecTest {

    private final MessageCodec codec = new MessageCodec();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void decodesCreateGame() throws ProtocolException {
        IncomingMessage message = codec.decode("""
                {"type":"CREATE_GAME","gameId":"g1","map":"village","players":["p1","p2","p3"],\
                "teams":{"VILLAGER":2,"WEREWOLF":1}}""");

        assertEquals(new CreateGameMessage("g1", "village", List.of("p1", "p2", "p3"),
                Map.of("VILLAGER", 2, "WEREWOLF", 1)), message);
    }

    @Test
    void decodesMovePlayer() throws ProtocolException {
        IncomingMessage message = codec.decode(
                "{\"type\":\"MOVE_PLAYER\",\"gameId\":\"g1\",\"playerId\":\"p1\",\"destination\":\"mill\"}");

        assertEquals(new MovePlayerMessage("g1", "p1", "mill"), message);
    }

    @Test
    void decodesListMaps() throws ProtocolException {
        assertEquals(new ListMapsMessage(), codec.decode("{\"type\":\"LIST_MAPS\"}"));
    }

    @Test
    void decodesGetMap() throws ProtocolException {
        assertEquals(new GetMapMessage("village"), codec.decode("{\"type\":\"GET_MAP\",\"map\":\"village\"}"));
    }

    @Test
    void decodesKillPlayer() throws ProtocolException {
        IncomingMessage message = codec.decode("{\"type\":\"KILL_PLAYER\",\"gameId\":\"g1\",\"target\":\"p2\"}");

        assertEquals(new KillPlayerMessage("g1", "p2"), message);
    }

    @Test
    void acceptsTheTypeAnywhereInTheObject() throws ProtocolException {
        IncomingMessage message = codec.decode("{\"gameId\":\"g1\",\"target\":\"p2\",\"type\":\"KILL_PLAYER\"}");

        assertEquals(new KillPlayerMessage("g1", "p2"), message);
    }

    @Test
    void ignoresUnknownFields() throws ProtocolException {
        IncomingMessage message =
                codec.decode("{\"type\":\"KILL_PLAYER\",\"gameId\":\"g1\",\"target\":\"p2\",\"extra\":42}");

        assertEquals(new KillPlayerMessage("g1", "p2"), message);
    }

    @Test
    void leavesMissingFieldsNull() throws ProtocolException {
        CreateGameMessage message = (CreateGameMessage) codec.decode("{\"type\":\"CREATE_GAME\"}");

        assertNull(message.gameId());
        assertNull(message.players());
        assertNull(message.teams());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "null"})
    void rejectsEmptyMessages(String line) {
        assertThrows(ProtocolException.class, () -> codec.decode(line));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "not json",
            "{\"type\":\"KILL_PLAYER\"",
            "{\"gameId\":\"g1\"}",
            "{\"type\":\"DANCE\",\"gameId\":\"g1\"}",
            "{\"type\":42}",
            "[1,2,3]",
            "{\"type\":\"CREATE_GAME\",\"players\":\"p1\"}",
            "{\"type\":\"CREATE_GAME\",\"teams\":{\"VILLAGER\":\"many\"}}"
    })
    void rejectsMalformedMessages(String line) {
        ProtocolException error = assertThrows(ProtocolException.class, () -> codec.decode(line));
        assertTrue(error.getMessage().startsWith("malformed message"), error.getMessage());
    }

    private JsonNode encode(OutgoingMessage message) throws Exception {
        String json = codec.encode(message);
        assertFalse(json.contains("\n"), "a message must fit on one line");
        return mapper.readTree(json);
    }

    @Test
    void encodesGameCreated() throws Exception {
        Map<String, String> assignments = new LinkedHashMap<>();
        assignments.put("p1", "VILLAGER");
        assignments.put("p2", "WEREWOLF");
        Map<String, String> positions = new LinkedHashMap<>();
        positions.put("p1", "church");
        positions.put("p2", "farm");

        JsonNode json = encode(new GameCreatedMessage("g1", "village", assignments, positions));

        assertEquals("GAME_CREATED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("village", json.get("map").asText());
        assertEquals("VILLAGER", json.get("assignments").get("p1").asText());
        assertEquals("WEREWOLF", json.get("assignments").get("p2").asText());
        assertEquals("church", json.get("positions").get("p1").asText());
        assertEquals("farm", json.get("positions").get("p2").asText());
    }

    @Test
    void encodesPlayerMoved() throws Exception {
        JsonNode json = encode(new PlayerMovedMessage("g1", "p1", "farm", "mill"));

        assertEquals("PLAYER_MOVED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("p1", json.get("playerId").asText());
        assertEquals("farm", json.get("from").asText());
        assertEquals("mill", json.get("to").asText());
    }

    @Test
    void encodesMapList() throws Exception {
        JsonNode json = encode(new MapListMessage(List.of(
                new MapListMessage.MapSummary("hamlet", "small", List.of(2, 3, 4)))));

        assertEquals("MAP_LIST", json.get("type").asText());
        JsonNode map = json.get("maps").get(0);
        assertEquals("hamlet", map.get("name").asText());
        assertEquals("small", map.get("description").asText());
        assertEquals(List.of(2, 3, 4), mapper.convertValue(map.get("playerCounts"), List.class));
    }

    @Test
    void encodesMapDetails() throws Exception {
        Map<Integer, List<String>> spawns = new LinkedHashMap<>();
        spawns.put(2, List.of("a", "b"));
        JsonNode json = encode(new MapDetailsMessage("duo", "two places",
                List.of(new MapDetailsMessage.Node("a", 2), new MapDetailsMessage.Node("b", 1)),
                List.of(List.of("a", "b")), spawns));

        assertEquals("MAP_DETAILS", json.get("type").asText());
        assertEquals("duo", json.get("name").asText());
        assertEquals("a", json.get("nodes").get(0).get("name").asText());
        assertEquals(2, json.get("nodes").get(0).get("capacity").asInt());
        assertEquals(List.of("a", "b"), mapper.convertValue(json.get("edges").get(0), List.class));
        assertEquals(List.of("a", "b"), mapper.convertValue(json.get("spawns").get("2"), List.class));
    }

    @Test
    void encodesMapNotFound() throws Exception {
        JsonNode json = encode(new MapNotFoundMessage("atlantis", "unknown map: atlantis"));

        assertEquals("MAP_NOT_FOUND", json.get("type").asText());
        assertEquals("atlantis", json.get("map").asText());
        assertEquals("unknown map: atlantis", json.get("reason").asText());
    }

    @Test
    void encodesGameRejected() throws Exception {
        JsonNode json = encode(new GameRejectedMessage("g1", "player list is empty"));

        assertEquals("GAME_REJECTED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("player list is empty", json.get("reason").asText());
    }

    @Test
    void encodesMissingValuesAsNull() throws Exception {
        JsonNode json = encode(new GameRejectedMessage(null, "game id is missing"));

        assertTrue(json.get("gameId").isNull());
    }

    @Test
    void encodesPlayerKilled() throws Exception {
        JsonNode json = encode(new PlayerKilledMessage("g1", "p2"));

        assertEquals("PLAYER_KILLED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("p2", json.get("playerId").asText());
    }

    @Test
    void encodesEventRejected() throws Exception {
        JsonNode json = encode(new EventRejectedMessage("g1", "KILL_PLAYER", "player p2 is already dead"));

        assertEquals("EVENT_REJECTED", json.get("type").asText());
        assertEquals("KILL_PLAYER", json.get("eventType").asText());
        assertEquals("player p2 is already dead", json.get("reason").asText());
    }

    @Test
    void encodesGameEnded() throws Exception {
        JsonNode json = encode(new GameEndedMessage("g1", "VILLAGER", List.of("p1", "p3")));

        assertEquals("GAME_ENDED", json.get("type").asText());
        assertEquals("VILLAGER", json.get("winningTeam").asText());
        assertEquals(List.of("p1", "p3"), mapper.convertValue(json.get("winners"), List.class));
    }

    @Test
    void encodesCoreShutdown() throws Exception {
        JsonNode json = encode(new CoreShutdownMessage("core is shutting down", List.of("g1", "g2")));

        assertEquals("CORE_SHUTDOWN", json.get("type").asText());
        assertEquals("core is shutting down", json.get("reason").asText());
        assertEquals(List.of("g1", "g2"), mapper.convertValue(json.get("interruptedGames"), List.class));
    }

    @Test
    void coreShutdownCopiesItsGames() {
        List<String> games = new java.util.ArrayList<>(List.of("g1"));
        CoreShutdownMessage message = new CoreShutdownMessage("bye", games);
        games.add("g2");

        assertEquals(List.of("g1"), message.interruptedGames());
    }

    @Test
    void encodesErrorOnOneLineEvenWithLineBreaks() throws Exception {
        JsonNode json = encode(new ErrorMessage("line 1\nline 2"));

        assertEquals("ERROR", json.get("type").asText());
        assertEquals("line 1\nline 2", json.get("reason").asText());
    }
}
