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
        Map<String, Integer> teams = new LinkedHashMap<>();
        teams.put("VILLAGER", 3);
        teams.put("WEREWOLF", 2);

        String sent = jsonMapper.writeValueAsString(
                new CoreCommand.CreateGame("g1", List.of("p1", "p2", "p3", "p4", "p5"), teams));

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"CREATE_GAME","gameId":"g1","players":["p1","p2","p3","p4","p5"],"teams":{"VILLAGER":3,"WEREWOLF":2}}
                """));
    }

    @Test
    void killPlayerIsSerializedAsTheCoreExpects() {
        String sent = jsonMapper.writeValueAsString(new CoreCommand.KillPlayer("g1", "p3"));

        assertThat(json(sent)).isEqualTo(json("""
                {"type":"KILL_PLAYER","gameId":"g1","target":"p3"}
                """));
    }

    // --- Core → backend ---

    @Test
    void decodesGameCreated() {
        assertThat(protocol.decode(json("""
                {"type":"GAME_CREATED","gameId":"g1","assignments":{"p1":"VILLAGER","p2":"WEREWOLF"}}
                """))).contains(new CoreEvent.GameCreated("g1", Map.of("p1", "VILLAGER", "p2", "WEREWOLF")));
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
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p3"}
                """))).contains(new CoreEvent.PlayerKilled("g1", "p3"));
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
                {"type":"PLAYER_KILLED","gameId":"g1","playerId":"p3","cause":"vote"}
                """))).contains(new CoreEvent.PlayerKilled("g1", "p3"));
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
