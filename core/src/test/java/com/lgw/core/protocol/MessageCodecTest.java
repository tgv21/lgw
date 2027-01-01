package com.lgw.core.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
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
                "roles":{"villager":2,"werewolf":1},"phaseDurationSeconds":120}""");

        assertEquals(new CreateGameMessage("g1", "village", List.of("p1", "p2", "p3"),
                Map.of("villager", 2, "werewolf", 1), 120), message);
    }

    @Test
    void decodesTheRandomCoupleOfCreateGame() throws ProtocolException {
        CreateGameMessage message = (CreateGameMessage) codec.decode(
                "{\"type\":\"CREATE_GAME\",\"phaseDurationSeconds\":120,\"randomCouple\":true}");

        assertEquals(true, message.randomCouple());
    }

    @Test
    void decodesTheMoveCooldownOfCreateGame() throws ProtocolException {
        CreateGameMessage message = (CreateGameMessage) codec.decode(
                "{\"type\":\"CREATE_GAME\",\"phaseDurationSeconds\":120,\"moveCooldownSeconds\":15}");

        assertEquals(120, message.phaseDurationSeconds());
        assertEquals(15, message.moveCooldownSeconds());
    }

    @Test
    void decodesUseAbility() throws ProtocolException {
        IncomingMessage message = codec.decode("""
                {"type":"USE_ABILITY","gameId":"g1","playerId":"p1","ability":"MARK","target":"p2"}""");

        assertEquals(new UseAbilityMessage("g1", "p1", "MARK", "p2"), message);
    }

    @Test
    void decodesUseAbilityWithoutTarget() throws ProtocolException {
        IncomingMessage message = codec.decode("""
                {"type":"USE_ABILITY","gameId":"g1","playerId":"p1","ability":"MARK"}""");

        assertEquals(new UseAbilityMessage("g1", "p1", "MARK", null), message);
    }

    @Test
    void decodesListRoles() throws ProtocolException {
        assertEquals(new ListRolesMessage(), codec.decode("{\"type\":\"LIST_ROLES\"}"));
    }

    @Test
    void listsTheRunningGames() throws ProtocolException {
        assertEquals(new ListGamesMessage(), codec.decode("{\"type\":\"LIST_GAMES\"}"));
        assertEquals("{\"type\":\"GAME_LIST\",\"gameIds\":[\"g1\",\"g2\"]}",
                codec.encode(new GameListMessage(java.util.List.of("g1", "g2"))));
    }

    @Test
    void decodesGetMarks() throws ProtocolException {
        assertEquals(new GetMarksMessage("g1"), codec.decode("{\"type\":\"GET_MARKS\",\"gameId\":\"g1\"}"));
        assertEquals(new GetMarksMessage(null), codec.decode("{\"type\":\"GET_MARKS\"}"));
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
        assertNull(message.roles());
        assertNull(message.phaseDurationSeconds());
        assertNull(message.moveCooldownSeconds());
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
            "{\"type\":\"CREATE_GAME\",\"roles\":{\"villager\":\"many\"}}",
            "{\"type\":\"CREATE_GAME\",\"phaseDurationSeconds\":\"long\"}",
            "{\"type\":\"CREATE_GAME\",\"moveCooldownSeconds\":\"short\"}"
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
        Map<String, String> roles = new LinkedHashMap<>();
        roles.put("p1", "villager");
        roles.put("p2", "werewolf");
        Map<String, String> teams = new LinkedHashMap<>();
        teams.put("p1", "VILLAGER");
        teams.put("p2", "WEREWOLF");
        Map<String, Integer> speeds = new LinkedHashMap<>();
        speeds.put("p1", 2);
        speeds.put("p2", 3);
        Map<String, String> positions = new LinkedHashMap<>();
        positions.put("p1", "church");
        positions.put("p2", "farm");

        JsonNode json = encode(new GameCreatedMessage("g1", "village", roles, teams, speeds, positions, "DAY", 1,
                300, 15));

        assertEquals("GAME_CREATED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("village", json.get("map").asText());
        assertEquals("villager", json.get("roles").get("p1").asText());
        assertEquals("werewolf", json.get("roles").get("p2").asText());
        assertEquals("VILLAGER", json.get("teams").get("p1").asText());
        assertEquals("WEREWOLF", json.get("teams").get("p2").asText());
        assertEquals(2, json.get("speeds").get("p1").asInt());
        assertEquals(3, json.get("speeds").get("p2").asInt());
        assertEquals("DAY", json.get("phase").asText());
        assertEquals(1, json.get("day").asInt());
        assertEquals(300, json.get("phaseDurationSeconds").asLong());
        assertEquals(15, json.get("moveCooldownSeconds").asLong());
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
        JsonNode json = encode(new PlayerKilledMessage("g1", "p2", "p1", "MARK"));

        assertEquals("PLAYER_KILLED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("p2", json.get("playerId").asText());
        assertEquals("p1", json.get("killerId").asText());
        assertEquals("MARK", json.get("cause").asText());
    }

    @Test
    void encodesAnAdministrativeKillWithoutKiller() throws Exception {
        JsonNode json = encode(new PlayerKilledMessage("g1", "p2", null, "ADMIN"));

        assertTrue(json.get("killerId").isNull());
        assertEquals("ADMIN", json.get("cause").asText());
    }

    @Test
    void encodesPlayerMarked() throws Exception {
        JsonNode json = encode(new PlayerMarkedMessage("g1", "p1", "p2"));

        assertEquals("PLAYER_MARKED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("p1", json.get("playerId").asText());
        assertEquals("p2", json.get("target").asText());
    }

    @Test
    void encodesRoleSeen() throws Exception {
        JsonNode json = encode(new RoleSeenMessage("g1", "p1", "p2", "warwick"));

        assertEquals("ROLE_SEEN", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("p1", json.get("playerId").asText());
        assertEquals("p2", json.get("target").asText());
        assertEquals("warwick", json.get("role").asText());
    }

    @Test
    void encodesRoleAnnouncedWithoutPlayers() throws Exception {
        JsonNode json = encode(new RoleAnnouncedMessage("g1", "werewolf"));

        assertEquals("ROLE_ANNOUNCED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("werewolf", json.get("role").asText());
        assertEquals(3, json.size(), "type, gameId and role only");
    }

    @Test
    void encodesPlayerProtected() throws Exception {
        JsonNode json = encode(new PlayerProtectedMessage("g1", "p1", "p2"));

        assertEquals("PLAYER_PROTECTED", json.get("type").asText());
        assertEquals("p1", json.get("playerId").asText());
        assertEquals("p2", json.get("target").asText());
    }

    @Test
    void encodesIdiotRevealed() throws Exception {
        JsonNode json = encode(new IdiotRevealedMessage("g1", "p3"));

        assertEquals("IDIOT_REVEALED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("p3", json.get("playerId").asText());
    }

    @Test
    void encodesLonersSpotted() throws Exception {
        JsonNode json = encode(new LonersSpottedMessage("g1", "p1", List.of("farm", "mill")));

        assertEquals("LONERS_SPOTTED", json.get("type").asText());
        assertEquals("p1", json.get("playerId").asText());
        assertEquals(2, json.get("places").size());
        assertEquals("farm", json.get("places").get(0).asText());
        assertEquals("mill", json.get("places").get(1).asText());
        assertEquals(0, encode(new LonersSpottedMessage("g1", "p1", List.of())).get("places").size());
    }

    @Test
    void encodesPlayersCounted() throws Exception {
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("mill", 2);
        counts.put("farm", 0);
        JsonNode json = encode(new PlayersCountedMessage("g1", "p1", counts));

        assertEquals("PLAYERS_COUNTED", json.get("type").asText());
        assertEquals("p1", json.get("playerId").asText());
        assertEquals("{\"mill\":2,\"farm\":0}", json.get("counts").toString());
    }

    @Test
    void encodesMarks() throws Exception {
        Map<String, List<String>> marks = new LinkedHashMap<>();
        marks.put("p3", List.of("p1", "p2"));
        marks.put("p1", List.of("p2"));
        JsonNode json = encode(new MarksMessage("g1", "NIGHT", 2, marks));

        assertEquals("MARKS", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("NIGHT", json.get("phase").asText());
        assertEquals(2, json.get("day").asInt());
        assertEquals(2, json.get("marks").get("p3").size());
        assertEquals("p2", json.get("marks").get("p3").get(1).asText());
        List<String> order = new ArrayList<>();
        json.get("marks").fieldNames().forEachRemaining(order::add);
        assertEquals(List.of("p3", "p1"), order);
    }

    @Test
    void encodesQueryRejected() throws Exception {
        JsonNode json = encode(new QueryRejectedMessage("g1", "GET_MARKS", "unknown game: g1"));

        assertEquals("QUERY_REJECTED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("GET_MARKS", json.get("query").asText());
        assertEquals("unknown game: g1", json.get("reason").asText());
    }

    @Test
    void encodesVoteCastWithoutItsTarget() throws Exception {
        JsonNode json = encode(new VoteCastMessage("g1", "p1"));

        assertEquals("VOTE_CAST", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("p1", json.get("playerId").asText());
        assertEquals(3, json.size());
    }

    @Test
    void encodesVoteResult() throws Exception {
        Map<String, Integer> votes = new LinkedHashMap<>();
        votes.put("p2", 2);
        votes.put("p1", 1);
        JsonNode json = encode(new VoteResultMessage("g1", 3, votes, "p2"));

        assertEquals("VOTE_RESULT", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals(3, json.get("day").asInt());
        assertEquals(2, json.get("votes").get("p2").asInt());
        assertEquals(1, json.get("votes").get("p1").asInt());
        List<String> order = new ArrayList<>();
        json.get("votes").fieldNames().forEachRemaining(order::add);
        assertEquals(List.of("p2", "p1"), order, "players in the order of the result");
        assertEquals("p2", json.get("eliminatedId").asText());
    }

    @Test
    void encodesAVoteResultWithoutElimination() throws Exception {
        JsonNode json = encode(new VoteResultMessage("g1", 1, Map.of(), null));

        assertEquals(0, json.get("votes").size());
        assertTrue(json.get("eliminatedId").isNull());
    }

    @Test
    void encodesPhaseChanged() throws Exception {
        JsonNode json = encode(new PhaseChangedMessage("g1", "NIGHT", 2));

        assertEquals("PHASE_CHANGED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("NIGHT", json.get("phase").asText());
        assertEquals(2, json.get("day").asInt());
    }

    @Test
    void encodesRoleList() throws Exception {
        JsonNode json = encode(new RoleListMessage(List.of(
                new RoleListMessage.RoleSummary("villager", "VILLAGER", 2, List.of()),
                new RoleListMessage.RoleSummary("werewolf", "WEREWOLF", 3,
                        List.of(new RoleListMessage.AbilitySummary("MARK", "kill", "1 per phase", false),
                                new RoleListMessage.AbilitySummary("NIGHT_SPEED", "fast", "passive", true))))));

        assertEquals("ROLE_LIST", json.get("type").asText());
        JsonNode roles = json.get("roles");
        assertEquals(2, roles.size());
        assertEquals("villager", roles.get(0).get("name").asText());
        assertEquals("VILLAGER", roles.get(0).get("baseTeam").asText());
        assertEquals(2, roles.get(0).get("defaultSpeed").asInt());
        assertEquals(3, roles.get(1).get("defaultSpeed").asInt());
        assertEquals(0, roles.get(0).get("abilities").size());
        assertEquals("MARK", roles.get(1).get("abilities").get(0).get("name").asText());
        assertEquals("kill", roles.get(1).get("abilities").get(0).get("description").asText());
        assertEquals("1 per phase", roles.get(1).get("abilities").get(0).get("limit").asText());
        assertFalse(roles.get(1).get("abilities").get(0).get("passive").asBoolean());
        assertTrue(roles.get(1).get("abilities").get(1).get("passive").asBoolean());
        assertEquals("passive", roles.get(1).get("abilities").get(1).get("limit").asText());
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

    @Test
    void encodesCorpseAppearedAndRemoved() throws Exception {
        JsonNode appeared = encode(new CorpseAppearedMessage("g1", "p2", "farm"));
        JsonNode removed = encode(new CorpseRemovedMessage("g1", "p2", "farm"));

        assertEquals("CORPSE_APPEARED", appeared.get("type").asText());
        assertEquals("CORPSE_REMOVED", removed.get("type").asText());
        for (JsonNode json : List.of(appeared, removed)) {
            assertEquals("g1", json.get("gameId").asText());
            assertEquals("p2", json.get("playerId").asText());
            assertEquals("farm", json.get("place").asText());
        }
    }

    @Test
    void encodesPlayerRevived() throws Exception {
        JsonNode json = encode(new PlayerRevivedMessage("g1", "p1", "p3", "mill"));

        assertEquals("PLAYER_REVIVED", json.get("type").asText());
        assertEquals("g1", json.get("gameId").asText());
        assertEquals("p1", json.get("reviverId").asText());
        assertEquals("p3", json.get("playerId").asText());
        assertEquals("mill", json.get("place").asText());
    }

    @Test
    void decodesUseAbilityWithASecondTargetARoleAndAPlace() throws ProtocolException {
        IncomingMessage message = codec.decode("""
                {"type":"USE_ABILITY","gameId":"g1","playerId":"p1","ability":"PAIR","target":"p2",\
                "secondTarget":"p3","role":"seer","place":"well"}""");

        assertEquals(new UseAbilityMessage("g1", "p1", "PAIR", "p2", "p3", "seer", "well"), message);
    }

    @Test
    void readsAndWritesTheMessagesOfTheMayor() throws Exception {
        assertEquals(new BreakTieMessage("g1", "p1", "p2"),
                codec.decode("{\"type\":\"BREAK_TIE\",\"gameId\":\"g1\",\"playerId\":\"p1\",\"target\":\"p2\"}"));
        assertEquals(new NameSuccessorMessage("g1", "p1", "p2"),
                codec.decode("{\"type\":\"NAME_SUCCESSOR\",\"gameId\":\"g1\",\"playerId\":\"p1\",\"target\":\"p2\"}"));
        assertEquals(new RemoveCorpseMessage("g1", "p1"),
                codec.decode("{\"type\":\"REMOVE_CORPSE\",\"gameId\":\"g1\",\"playerId\":\"p1\"}"));
        JsonNode tie = encode(new TieBreakStartedMessage("g1", "p1", List.of("p2", "p3"), 30));
        assertEquals("TIE_BREAK_STARTED", tie.get("type").asText());
        assertEquals("p3", tie.get("tied").get(1).asText());
        assertEquals(30, tie.get("durationSeconds").asInt());
        JsonNode succession = encode(new SuccessionOpenedMessage("g1", "p1", 30));
        assertEquals("SUCCESSION_OPENED", succession.get("type").asText());
        assertEquals(30, succession.get("durationSeconds").asInt());
        JsonNode named = encode(new MayorNamedMessage("g1", "p1", "p2", true));
        assertEquals("p1", named.get("previousId").asText());
        assertTrue(named.get("random").asBoolean());
    }

    @Test
    void readsAndWritesTheVotesToSkipThePhase() throws Exception {
        assertEquals(new SkipPhaseMessage("g1", "p1", true),
                codec.decode("{\"type\":\"SKIP_PHASE\",\"gameId\":\"g1\",\"playerId\":\"p1\",\"skip\":true}"));
        JsonNode voted = encode(new PhaseSkipVotedMessage("g1", "p1", false));
        assertEquals("PHASE_SKIP_VOTED", voted.get("type").asText());
        assertEquals("p1", voted.get("playerId").asText());
        assertFalse(voted.get("skip").asBoolean());
    }

    @Test
    void decodesSendCoupleMessage() throws ProtocolException {
        assertEquals(new SendCoupleMessageMessage("g1", "p1", "hello"),
                codec.decode("{\"type\":\"SEND_COUPLE_MESSAGE\",\"gameId\":\"g1\",\"playerId\":\"p1\",\"text\":\"hello\"}"));
    }

    @Test
    void encodesTheMessagesOfTheHunter() throws Exception {
        JsonNode available = encode(new DeathAbilityAvailableMessage("g1", "p1", "SHOOT"));
        assertEquals("DEATH_ABILITY_AVAILABLE", available.get("type").asText());
        assertEquals("g1", available.get("gameId").asText());
        assertEquals("p1", available.get("playerId").asText());
        assertEquals("SHOOT", available.get("ability").asText());

        JsonNode counted = encode(new MarksCountedMessage("g1", "p1", 2));
        assertEquals("MARKS_COUNTED", counted.get("type").asText());
        assertEquals("p1", counted.get("playerId").asText());
        assertEquals(2, counted.get("marks").asInt());
    }

    @Test
    void encodesBearGrowled() throws Exception {
        JsonNode json = encode(new BearGrowledMessage("g1", "p1", "farm", 3));

        assertEquals("BEAR_GROWLED", json.get("type").asText());
        assertEquals("p1", json.get("playerId").asText());
        assertEquals("farm", json.get("place").asText());
        assertEquals(3, json.get("werewolves").asInt());
    }

    @Test
    void encodesTheMessagesOfTheCouples() throws Exception {
        JsonNode formed = encode(new CoupleFormedMessage("g1", 1, "p1", "p2"));
        assertEquals("COUPLE_FORMED", formed.get("type").asText());
        assertEquals(1, formed.get("couple").asInt());
        assertEquals("p1", formed.get("playerId").asText());
        assertEquals("p2", formed.get("partnerId").asText());

        JsonNode joined = encode(new CoupleJoinedMessage("g1", 1, "p3", List.of("p1", "p2")));
        assertEquals("COUPLE_JOINED", joined.get("type").asText());
        assertEquals("p3", joined.get("playerId").asText());
        assertEquals("p1", joined.get("lovers").get(0).asText());
        assertEquals("p2", joined.get("lovers").get(1).asText());

        JsonNode left = encode(new CoupleLeftMessage("g1", 1, "p3", "VILLAGER"));
        assertEquals("COUPLE_LEFT", left.get("type").asText());
        assertEquals("VILLAGER", left.get("team").asText());

        JsonNode chat = encode(new CoupleChatMessage("g1", 2, "p1", "p2", "hello"));
        assertEquals("COUPLE_MESSAGE", chat.get("type").asText());
        assertEquals(2, chat.get("couple").asInt());
        assertEquals("p1", chat.get("playerId").asText());
        assertEquals("p2", chat.get("recipientId").asText());
        assertEquals("hello", chat.get("text").asText());
    }

    @Test
    void encodesTheMessagesOfKiraAndTheWhiteWerewolf() throws Exception {
        JsonNode guessed = encode(new RoleGuessedMessage("g1", "p1", "p2", "seer"));
        assertEquals("ROLE_GUESSED", guessed.get("type").asText());
        assertEquals("p2", guessed.get("target").asText());
        assertEquals("seer", guessed.get("role").asText());

        JsonNode prey = encode(new PreyChosenMessage("g1", "p1", "p2"));
        assertEquals("PREY_CHOSEN", prey.get("type").asText());
        assertEquals("p1", prey.get("playerId").asText());
        assertEquals("p2", prey.get("target").asText());
    }

    @Test
    void encodesTheMessagesOfTheInfection() throws Exception {
        JsonNode armed = encode(new InfectionArmedMessage("g1", "p1"));
        assertEquals("INFECTION_ARMED", armed.get("type").asText());
        assertEquals("p1", armed.get("playerId").asText());

        JsonNode infected = encode(new PlayerInfectedMessage("g1", "p2"));
        assertEquals("PLAYER_INFECTED", infected.get("type").asText());
        assertEquals("p2", infected.get("playerId").asText());

        JsonNode announced = encode(new InfectionAnnouncedMessage("g1"));
        assertEquals("INFECTION_ANNOUNCED", announced.get("type").asText());
        assertEquals("g1", announced.get("gameId").asText());
        assertFalse(announced.has("playerId"), "nobody is named");
    }

    @Test
    void encodesWhetherTheDeadPlayerWasInfected() throws Exception {
        assertTrue(encode(new PlayerKilledMessage("g1", "p1", null, "VOTE", true)).get("infected").asBoolean());
        assertFalse(encode(new PlayerKilledMessage("g1", "p1", null, "VOTE")).get("infected").asBoolean());
    }

    @Test
    void encodesADrawWithoutWinningTeam() throws Exception {
        JsonNode json = encode(new GameEndedMessage("g1", null, List.of()));

        assertTrue(json.get("winningTeam").isNull());
        assertEquals(0, json.get("winners").size());
    }
}
