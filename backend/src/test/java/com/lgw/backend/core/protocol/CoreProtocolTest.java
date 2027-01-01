package com.lgw.backend.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The JSON shapes follow the examples of {@code core/README.md}. */
class CoreProtocolTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final CoreProtocol protocol = new CoreProtocol(jsonMapper);

    private JsonNode json(String text) {
        return jsonMapper.readTree(text);
    }

    // --- Backend → core ---

    @Test
    void createGameIsSerializedAsTheCoreExpects() {
        Map<String, Integer> roles = new LinkedHashMap<>();
        roles.put("villager", 3);
        roles.put("werewolf", 2);

        String sent = jsonMapper.writeValueAsString(
                new CoreCommand.CreateGame("g1", "village", List.of("p1", "p2", "p3", "p4", "p5"), roles, 120, 15));

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"CREATE_GAME","gameId":"g1","map":"village","players":["p1","p2","p3","p4","p5"],"roles":{"villager":3,"werewolf":2},"phaseDurationSeconds":120,"moveCooldownSeconds":15,"randomCouple":false}
                """));
    }

    @Test
    void killPlayerIsSerializedAsTheCoreExpects() {
        String sent = jsonMapper.writeValueAsString(new CoreCommand.KillPlayer("g1", "p3"));

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"KILL_PLAYER","gameId":"g1","target":"p3"}
                """));
    }

    @Test
    void useAbilityIsSerializedAsTheCoreExpects() {
        String sent = jsonMapper.writeValueAsString(new CoreCommand.UseAbility("g1", "p4", "MARK", "p1"));

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"USE_ABILITY","gameId":"g1","playerId":"p4","ability":"MARK","target":"p1"}
                """));
    }

    @Test
    void useAbilityWithTheExtraTargetsIsSerializedAsTheCoreExpects() {
        String pair = jsonMapper.writeValueAsString(new CoreCommand.UseAbility("g1", "p3", "PAIR", "p1", "p5", null));
        String guess = jsonMapper.writeValueAsString(new CoreCommand.UseAbility("g1", "p4", "GUESS", "p2", null, "seer"));

        String teleport = jsonMapper.writeValueAsString(
                new CoreCommand.UseAbility("g1", "p5", "TELEPORT", null, null, null, "well"));

        assertThat(json(teleport)).isEqualTo(json("""
                {"type":"USE_ABILITY","gameId":"g1","playerId":"p5","ability":"TELEPORT","place":"well"}
                """));
        assertThat(json(pair)).isEqualTo(json("""
                {"type":"USE_ABILITY","gameId":"g1","playerId":"p3","ability":"PAIR","target":"p1","secondTarget":"p5"}
                """));
        assertThat(json(guess)).isEqualTo(json("""
                {"type":"USE_ABILITY","gameId":"g1","playerId":"p4","ability":"GUESS","target":"p2","role":"seer"}
                """));
    }

    @Test
    void sendCoupleMessageIsSerializedAsTheCoreExpects() {
        assertThat(json(jsonMapper.writeValueAsString(new CoreCommand.SendCoupleMessage("g1", "p1", "hi"))))
                .isEqualTo(json("""
                        {"type":"SEND_COUPLE_MESSAGE","gameId":"g1","playerId":"p1","text":"hi"}
                        """));
    }

    @Test
    void theMessagesOfTheNewRolesAreRead() {
        assertThat(jsonMapper.readValue("""
                {"type":"COUPLE_FORMED","gameId":"g1","couple":1,"playerId":"p1","partnerId":"p5"}
                """, CoreEvent.class)).isEqualTo(new CoreEvent.CoupleFormed("g1", 1, "p1", "p5"));
        assertThat(jsonMapper.readValue("""
                {"type":"BEAR_GROWLED","gameId":"g1","playerId":"p2","place":"mill","werewolves":2}
                """, CoreEvent.class)).isEqualTo(new CoreEvent.BearGrowled("g1", "p2", "mill", 2));
        assertThat(jsonMapper.readValue("""
                {"type":"INFECTION_ANNOUNCED","gameId":"g1"}
                """, CoreEvent.class)).isEqualTo(new CoreEvent.InfectionAnnounced("g1"));
        assertThat(jsonMapper.readValue("""
                {"type":"GAME_ENDED","gameId":"g1","winningTeam":null,"winners":[]}
                """, CoreEvent.class)).isEqualTo(new CoreEvent.GameEnded("g1", null, java.util.List.of()));
    }

    @Test
    void getMarksIsSerializedAsTheCoreExpects() {
        assertThat(json(jsonMapper.writeValueAsString(new CoreCommand.GetMarks("g1")))).isEqualTo(json("""
                {"type":"GET_MARKS","gameId":"g1"}
                """));
    }

    @Test
    void listRolesIsSerializedAsTheCoreExpects() {
        assertThat(json(jsonMapper.writeValueAsString(new CoreCommand.ListRoles()))).isEqualTo(json("""
                {"type":"LIST_ROLES"}
                """));
    }

    @Test
    void movePlayerIsSerializedAsTheCoreExpects() {
        String sent = jsonMapper.writeValueAsString(new CoreCommand.MovePlayer("g1", "p1", "square"));

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"MOVE_PLAYER","gameId":"g1","playerId":"p1","destination":"square"}
                """));
    }

    @Test
    void theRunningGamesAreAskedAndReadAsTheCoreExpects() {
        assertThat(json(jsonMapper.writeValueAsString(new CoreCommand.ListGames())))
                .isEqualTo(json("{\"type\":\"LIST_GAMES\"}"));
        assertThat(new CoreProtocol(jsonMapper).decode(json("{\"type\":\"GAME_LIST\",\"gameIds\":[\"g1\"]}")))
                .contains(new CoreEvent.GameList(java.util.List.of("g1")));
    }

    @Test
    void listMapsIsSerializedAsTheCoreExpects() {
        String sent = jsonMapper.writeValueAsString(new CoreCommand.ListMaps());

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"LIST_MAPS"}
                """));
    }

    @Test
    void getMapIsSerializedAsTheCoreExpects() {
        String sent = jsonMapper.writeValueAsString(new CoreCommand.GetMap("village"));

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"GET_MAP","map":"village"}
                """));
    }

    // --- Core → backend ---

    @Test
    void decodesPlayerMoved() {
        assertThat(protocol.decode(json("""
                {"type":"PLAYER_MOVED","gameId":"g1","playerId":"p1","from":"church","to":"square"}
                """))).contains(new CoreEvent.PlayerMoved("g1", "p1", "church", "square"));
    }

    @Test
    void decodesMapList() {
        assertThat(protocol.decode(json("""
                {"type":"MAP_LIST","maps":[{"name":"hamlet","description":"small","playerCounts":[2,3,4]}]}
                """))).contains(new CoreEvent.MapList(
                List.of(new CoreEvent.MapList.MapSummary("hamlet", "small", List.of(2, 3, 4)))));
    }

    @Test
    void decodesMapDetails() {
        assertThat(protocol.decode(json("""
                {"type":"MAP_DETAILS","name":"duo","description":"two places",
                 "nodes":[{"name":"a","capacity":2},{"name":"b","capacity":1}],
                 "edges":[["a","b"]],
                 "spawns":{"2":["a","b"]}}
                """))).contains(new CoreEvent.MapDetails("duo", "two places",
                List.of(new CoreEvent.MapDetails.Node("a", 2), new CoreEvent.MapDetails.Node("b", 1)),
                List.of(List.of("a", "b")),
                Map.of(2, List.of("a", "b"))));
    }

    @Test
    void decodesMapNotFound() {
        assertThat(protocol.decode(json("""
                {"type":"MAP_NOT_FOUND","map":"atlantis","reason":"unknown map: atlantis"}
                """))).contains(new CoreEvent.MapNotFound("atlantis", "unknown map: atlantis"));
    }

    @Test
    void decodesGameCreated() {
        assertThat(protocol.decode(json("""
                {"type":"GAME_CREATED","gameId":"g1","map":"hamlet",
                 "roles":{"p1":"villager","p2":"werewolf"},"teams":{"p1":"VILLAGER","p2":"WEREWOLF"},
                 "positions":{"p1":"barn","p2":"chapel"},"phase":"DAY","day":1,"phaseDurationSeconds":120}
                """))).contains(new CoreEvent.GameCreated("g1", "hamlet",
                Map.of("p1", "villager", "p2", "werewolf"), Map.of("p1", "VILLAGER", "p2", "WEREWOLF"),
                Map.of("p1", "barn", "p2", "chapel"), "DAY", 1, 120));
    }

    @Test
    void decodesTheMoveCooldownOfGameCreatedOrTheConstantOfAnOlderCore() {
        String created = """
                {"type":"GAME_CREATED","gameId":"g1","map":"hamlet","roles":{"p1":"villager"},
                 "teams":{"p1":"VILLAGER"},"speeds":{"p1":2},"positions":{"p1":"barn"},"phase":"DAY","day":1,
                 "phaseDurationSeconds":120%s}
                """;

        assertThat(protocol.decode(json(created.formatted(",\"moveCooldownSeconds\":5"))))
                .contains(new CoreEvent.GameCreated("g1", "hamlet", Map.of("p1", "villager"), Map.of("p1", "VILLAGER"),
                        Map.of("p1", 2), Map.of("p1", "barn"), "DAY", 1, 120, 5L));
        assertThat(protocol.decode(json(created.formatted(""))))
                .contains(new CoreEvent.GameCreated("g1", "hamlet", Map.of("p1", "villager"), Map.of("p1", "VILLAGER"),
                        Map.of("p1", 2), Map.of("p1", "barn"), "DAY", 1, 120, 20L));
    }

    @Test
    void decodesTheSpeedsOfGameCreated() {
        assertThat(protocol.decode(json("""
                {"type":"GAME_CREATED","gameId":"g1","map":"hamlet",
                 "roles":{"p1":"villager","p2":"werewolf"},"teams":{"p1":"VILLAGER","p2":"WEREWOLF"},
                 "speeds":{"p1":2,"p2":2},
                 "positions":{"p1":"barn","p2":"chapel"},"phase":"DAY","day":1,"phaseDurationSeconds":120}
                """))).contains(new CoreEvent.GameCreated("g1", "hamlet",
                Map.of("p1", "villager", "p2", "werewolf"), Map.of("p1", "VILLAGER", "p2", "WEREWOLF"),
                Map.of("p1", 2, "p2", 2), Map.of("p1", "barn", "p2", "chapel"), "DAY", 1, 120));
    }

    @Test
    void decodesTheDefaultSpeedAndThePassiveAbilitiesOfRoleList() {
        assertThat(protocol.decode(json("""
                {"type":"ROLE_LIST","roles":[{"name":"werewolf","baseTeam":"WEREWOLF","defaultSpeed":2,"abilities":[
                   {"name":"MARK","description":"mark at night","limit":"unlimited","passive":false},
                   {"name":"NIGHT_SPEED","description":"+1 speed at night","limit":"passive","passive":true}]}]}
                """))).contains(new CoreEvent.RoleList(List.of(
                new CoreEvent.RoleList.RoleSummary("werewolf", "WEREWOLF", 2, List.of(
                        new CoreEvent.RoleList.AbilitySummary("MARK", "mark at night", "unlimited", false),
                        new CoreEvent.RoleList.AbilitySummary("NIGHT_SPEED", "+1 speed at night", "passive",
                                true))))));
    }

    @Test
    void decodesGameRejected() {
        assertThat(protocol.decode(json("""
                {"type":"GAME_REJECTED","gameId":"g1","reason":"at least 2 teams are required"}
                """))).contains(new CoreEvent.GameRejected("g1", "at least 2 teams are required"));
    }

    @Test
    void decodesPlayerKilled() {
        assertThat(protocol.decode(json("""
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p3","killerId":"p4"}
                """))).contains(new CoreEvent.PlayerKilled("g1", "p3", "p4"));
        assertThat(protocol.decode(json("""
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p3","killerId":null}
                """))).contains(new CoreEvent.PlayerKilled("g1", "p3", null));
    }

    @Test
    void decodesTheCauseOfADeath() {
        assertThat(protocol.decode(json("""
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p3","killerId":null,"cause":"WEREWOLVES"}
                """))).contains(new CoreEvent.PlayerKilled("g1", "p3", null, "WEREWOLVES"));
        CoreEvent byVote = protocol.decode(json("""
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p3","killerId":null,"cause":"VOTE"}
                """)).orElseThrow();
        assertThat(byVote).isEqualTo(new CoreEvent.PlayerKilled("g1", "p3", null, "VOTE"));
        assertThat(((CoreEvent.PlayerKilled) byVote).byVote()).isTrue();
        assertThat(new CoreEvent.PlayerKilled("g1", "p3", null, "WEREWOLVES").byWerewolves()).isTrue();
        assertThat(((CoreEvent.PlayerKilled) byVote).byWerewolves()).isFalse();
    }

    @Test
    void decodesPlayerMarked() {
        assertThat(protocol.decode(json("""
                {"type":"PLAYER_MARKED","gameId":"g1","playerId":"p4","target":"p1"}
                """))).contains(new CoreEvent.PlayerMarked("g1", "p4", "p1"));
    }

    @Test
    void decodesMarksKeepingTheOrderOfTheCore() {
        CoreEvent.Marks marks = (CoreEvent.Marks) protocol.decode(json("""
                {"type":"MARKS","gameId":"g1","phase":"NIGHT","day":2,"marks":{"p3":["p4","p5"],"p1":["p4"]}}
                """)).orElseThrow();

        assertThat(marks).isEqualTo(new CoreEvent.Marks("g1", "NIGHT", 2,
                Map.of("p3", List.of("p4", "p5"), "p1", List.of("p4"))));
        assertThat(marks.marks().keySet()).containsExactly("p3", "p1");
        assertThat(protocol.decode(json("""
                {"type":"MARKS","gameId":"g1","phase":"DAY","day":3,"marks":{}}
                """))).contains(new CoreEvent.Marks("g1", "DAY", 3, Map.of()));
    }

    @Test
    void decodesQueryRejected() {
        assertThat(protocol.decode(json("""
                {"type":"QUERY_REJECTED","gameId":"g9","query":"GET_MARKS","reason":"unknown game: g9"}
                """))).contains(new CoreEvent.QueryRejected("g9", "GET_MARKS", "unknown game: g9"));
    }

    @Test
    void decodesVoteCast() {
        assertThat(protocol.decode(json("""
                {"type":"VOTE_CAST","gameId":"g1","playerId":"p2"}
                """))).contains(new CoreEvent.VoteCast("g1", "p2"));
    }

    @Test
    void decodesTheTeleportationsAndTheNewSeats() {
        assertThat(protocol.decode(json("""
                {"type":"PLAYER_TELEPORTED","gameId":"g1","playerId":"p1","target":"p2","from":"well","to":"barn"}
                """))).contains(new CoreEvent.PlayerTeleported("g1", "p1", "p2", "well", "barn"));
        assertThat(protocol.decode(json("""
                {"type":"PLACE_SCATTERED","gameId":"g1","playerId":"p1","place":"well"}
                """))).contains(new CoreEvent.PlaceScattered("g1", "p1", "well"));
        assertThat(protocol.decode(json("""
                {"type":"PLACES_ENLARGED","gameId":"g1","extraCapacity":2}
                """))).contains(new CoreEvent.PlacesEnlarged("g1", 2));
    }

    @Test
    void decodesTheMessagesOfTheSeersTheBodyguardWarwickAndTheIdiot() {
        assertThat(protocol.decode(json("""
                {"type":"ROLE_SEEN","gameId":"g1","playerId":"p1","target":"p2","role":"werewolf"}
                """))).contains(new CoreEvent.RoleSeen("g1", "p1", "p2", "werewolf"));
        assertThat(protocol.decode(json("""
                {"type":"ROLE_ANNOUNCED","gameId":"g1","role":"werewolf"}
                """))).contains(new CoreEvent.RoleAnnounced("g1", "werewolf"));
        assertThat(protocol.decode(json("""
                {"type":"PLAYER_PROTECTED","gameId":"g1","playerId":"p3","target":"p3"}
                """))).contains(new CoreEvent.PlayerProtected("g1", "p3", "p3"));
        assertThat(protocol.decode(json("""
                {"type":"IDIOT_REVEALED","gameId":"g1","playerId":"p4"}
                """))).contains(new CoreEvent.IdiotRevealed("g1", "p4"));
        assertThat(protocol.decode(json("""
                {"type":"LONERS_SPOTTED","gameId":"g1","playerId":"p5","places":["mill","well"]}
                """))).contains(new CoreEvent.LonersSpotted("g1", "p5", List.of("mill", "well")));
        assertThat(protocol.decode(json("""
                {"type":"PLAYERS_COUNTED","gameId":"g1","playerId":"p6","counts":{"mill":2,"well":0}}
                """))).contains(new CoreEvent.PlayersCounted("g1", "p6", Map.of("mill", 2, "well", 0)));
    }

    @Test
    void decodesTheCorpsesTheRevivalAndTheKillOfTheAssassin() {
        assertThat(protocol.decode(json("""
                {"type":"CORPSE_APPEARED","gameId":"g1","playerId":"p2","place":"mill"}
                """))).contains(new CoreEvent.CorpseAppeared("g1", "p2", "mill"));
        assertThat(protocol.decode(json("""
                {"type":"CORPSE_REMOVED","gameId":"g1","playerId":"p2","place":"mill"}
                """))).contains(new CoreEvent.CorpseRemoved("g1", "p2", "mill"));
        assertThat(protocol.decode(json("""
                {"type":"PLAYER_REVIVED","gameId":"g1","reviverId":"p1","playerId":"p2","place":"mill"}
                """))).contains(new CoreEvent.PlayerRevived("g1", "p1", "p2", "mill"));
        CoreEvent killed = protocol.decode(json("""
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p2","killerId":"p3","cause":"ASSASSIN"}
                """)).orElseThrow();
        assertThat(killed).isEqualTo(new CoreEvent.PlayerKilled("g1", "p2", "p3", "ASSASSIN"));
        assertThat(((CoreEvent.PlayerKilled) killed).byAssassin()).isTrue();
        assertThat(protocol.decode(json("""
                {"type":"GAME_ENDED","gameId":"g1","winningTeam":"SOLO","winners":["p3"]}
                """))).contains(new CoreEvent.GameEnded("g1", "SOLO", List.of("p3")));
    }

    @Test
    void decodesVoteResult() {
        Map<String, Integer> votes = new LinkedHashMap<>();
        votes.put("p4", 3);
        votes.put("p1", 1);
        assertThat(protocol.decode(json("""
                {"type":"VOTE_RESULT","gameId":"g1","day":2,"votes":{"p4":3,"p1":1},"eliminatedId":"p4"}
                """))).contains(new CoreEvent.VoteResult("g1", 2, votes, "p4"));
        assertThat(protocol.decode(json("""
                {"type":"VOTE_RESULT","gameId":"g1","day":1,"votes":{},"eliminatedId":null}
                """))).contains(new CoreEvent.VoteResult("g1", 1, Map.of(), null));
    }

    @Test
    void decodesPhaseChanged() {
        assertThat(protocol.decode(json("""
                {"type":"PHASE_CHANGED","gameId":"g1","phase":"NIGHT","day":1}
                """))).contains(new CoreEvent.PhaseChanged("g1", "NIGHT", 1));
    }

    @Test
    void decodesRoleList() {
        assertThat(protocol.decode(json("""
                {"type":"ROLE_LIST","roles":[{"name":"villager","baseTeam":"VILLAGER","abilities":[]},
                 {"name":"werewolf","baseTeam":"WEREWOLF","abilities":[
                   {"name":"MARK","description":"mark at night","limit":"unlimited"}]}]}
                """))).contains(new CoreEvent.RoleList(List.of(
                new CoreEvent.RoleList.RoleSummary("villager", "VILLAGER", List.of()),
                new CoreEvent.RoleList.RoleSummary("werewolf", "WEREWOLF", List.of(
                        new CoreEvent.RoleList.AbilitySummary("MARK", "mark at night", "unlimited"))))));
    }

    @Test
    void decodesEventRejected() {
        assertThat(protocol.decode(json("""
                {"type":"EVENT_REJECTED","gameId":"g1","eventType":"KILL_PLAYER","reason":"player is already dead"}
                """))).contains(new CoreEvent.EventRejected("g1", "KILL_PLAYER", "player is already dead"));
    }

    @Test
    void decodesGameEnded() {
        assertThat(protocol.decode(json("""
                {"type":"GAME_ENDED","gameId":"g1","winningTeam":"VILLAGER","winners":["p1","p2","p3"]}
                """))).contains(new CoreEvent.GameEnded("g1", "VILLAGER", List.of("p1", "p2", "p3")));
    }

    @Test
    void decodesError() {
        assertThat(protocol.decode(json("""
                {"type":"ERROR","reason":"malformed message"}
                """))).contains(new CoreEvent.Error("malformed message"));
    }

    @Test
    void decodesCoreShutdown() {
        assertThat(protocol.decode(json("""
                {"type":"CORE_SHUTDOWN","reason":"core is shutting down","interruptedGames":["g1","g2"]}
                """))).contains(new CoreEvent.CoreShutdown("core is shutting down", List.of("g1", "g2")));
    }

    @Test
    void unknownFieldsAreIgnored() {
        assertThat(protocol.decode(json("""
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p3","weapon":"claws"}
                """))).contains(new CoreEvent.PlayerKilled("g1", "p3", null));
    }

    @Test
    void unknownTypeIsIgnored() {
        assertThat(protocol.decode(json("""
                {"type":"NIGHT_STARTED","gameId":"g1"}
                """))).isEmpty();
    }

    @Test
    void missingTypeIsIgnored() {
        assertThat(protocol.decode(json("""
                {"gameId":"g1"}
                """))).isEmpty();
    }
}
