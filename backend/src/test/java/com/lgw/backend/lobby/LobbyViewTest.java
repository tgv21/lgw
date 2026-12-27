package com.lgw.backend.lobby;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LobbyViewTest {

    private static LobbyView lobby(boolean compositionVisible) {
        return new LobbyView("l1", LobbyStatus.WAITING, "alice", "hamlet", Map.of("villager", 2, "werewolf", 1),
                true, 120, 20, compositionVisible,
                List.of(new LobbyView.Member("alice", "Alice", null), new LobbyView.Member("bob", "Bob", null)),
                List.of(), null, Instant.parse("2026-12-20T12:00:00Z"));
    }

    @Test
    void everybodySeesAVisibleComposition() {
        assertThat(lobby(true).visibleTo("bob").roles()).containsEntry("werewolf", 1);
        assertThat(lobby(true).visibleTo("mallory").roles()).containsEntry("werewolf", 1);
    }

    @Test
    void onlyTheHostSeesAHiddenComposition() {
        assertThat(lobby(false).visibleTo("alice").roles()).containsEntry("werewolf", 1);
        assertThat(lobby(false).visibleTo("bob").roles()).isNull();
        assertThat(lobby(false).visibleTo("mallory").roles()).isNull();
        // The rest is unchanged.
        assertThat(lobby(false).visibleTo("bob").members()).hasSize(2);
        assertThat(lobby(false).visibleTo("bob").compositionVisible()).isFalse();
    }
}
