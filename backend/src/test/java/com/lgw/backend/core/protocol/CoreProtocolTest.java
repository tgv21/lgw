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
                new CoreCommand.CreateGame("g1", "village", List.of("p1", "p2", "p3", "p4", "p5"), roles, 120));

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"CREATE_GAME","gameId":"g1","map":"village","players":["p1","p2","p3","p4","p5"],"roles":{"villager":3,"werewolf":2},"phaseDurationSeconds":120}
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
        String sent = jsonMapper.writeValueAsString(new CoreCommand.UseAbility("g1", "p4", "NIGHT_KILL", "p1"));

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"USE_ABILITY","gameId":"g1","playerId":"p4","ability":"NIGHT_KILL","target":"p1"}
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
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p3","killerId":"p4","cause":"NIGHT_KILL"}
                """))).contains(new CoreEvent.PlayerKilled("g1", "p3", "p4", "NIGHT_KILL"));
        CoreEvent byVote = protocol.decode(json("""
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p3","killerId":null,"cause":"VOTE"}
                """)).orElseThrow();
        assertThat(byVote).isEqualTo(new CoreEvent.PlayerKilled("g1", "p3", null, "VOTE"));
        assertThat(((CoreEvent.PlayerKilled) byVote).byVote()).isTrue();
    }

    @Test
    void decodesVoteCast() {
        assertThat(protocol.decode(json("""
                {"type":"VOTE_CAST","gameId":"g1","playerId":"p2"}
                """))).contains(new CoreEvent.VoteCast("g1", "p2"));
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
                   {"name":"NIGHT_KILL","description":"kill at night","limit":"1 per phase"}]}]}
                """))).contains(new CoreEvent.RoleList(List.of(
                new CoreEvent.RoleList.RoleSummary("villager", "VILLAGER", List.of()),
                new CoreEvent.RoleList.RoleSummary("werewolf", "WEREWOLF", List.of(
                        new CoreEvent.RoleList.AbilitySummary("NIGHT_KILL", "kill at night", "1 per phase"))))));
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
