package com.lgw.backend.voice;

import static org.assertj.core.api.Assertions.assertThat;

import com.lgw.backend.game.VoiceGroups;
import com.lgw.backend.lobby.LobbyStatus;
import com.lgw.backend.lobby.LobbyView;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class VoicePlanTest {

    private static LobbyView lobby(String id, String... members) {
        return new LobbyView(id, LobbyStatus.WAITING, members[0], "village", Map.of(), false, 60, true,
                Stream.of(members).map(m -> new LobbyView.Member(m, m.toUpperCase(), null)).toList(), List.of(), null,
                Instant.EPOCH);
    }

    @Test
    void aPlayerIsInASinglePlace() {
        VoicePlan plan = VoicePlan.of(List.of(lobby("l1", "ana", "bob")), List.of(
                new VoiceGroups(List.of(Set.of("cat")), Set.of("ana", "dan")),
                new VoiceGroups(List.of(Set.of("dan", "eve"), Set.of("bob")), Set.of("cat", "fay"))));

        assertThat(plan.lobbies()).containsOnly(
                Map.entry("l1", new VoicePlan.LobbyRoom("ANA", Set.of("ana", "bob"))));
        // Alive in the older game wins over dead in the newer one.
        assertThat(plan.groups()).containsExactly(Set.of("cat"), Set.of("dan", "eve"), Set.of("fay"));
    }
}
