package com.lgw.backend.lobby;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lgw.backend.role.GameRole;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The roles drawn from the size of each team. */
class RoleDrawTest {

    private static final Map<String, String> TEAM_OF = Map.of("villager", "VILLAGER", "seer", "VILLAGER",
            "witch", "VILLAGER", "werewolf", "WEREWOLF", "warwick", "WEREWOLF", "kira", "SOLO", "assassin", "SOLO");
    private static final List<GameRole> ROLES = TEAM_OF.entrySet().stream()
            .map(entry -> role(entry.getKey(), entry.getValue())).toList();

    private final RoleDraw draw = new RoleDraw(new Random(42));

    private static GameRole role(String name, String team) {
        return new GameRole(name, team, List.of());
    }

    private static int count(Map<String, Integer> drawn, String team) {
        return drawn.entrySet().stream().filter(entry -> TEAM_OF.get(entry.getKey()).equals(team))
                .mapToInt(Map.Entry::getValue).sum();
    }

    @Test
    void everyTeamHasItsSizeAndEveryPowerIsUnique() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            Map<String, Integer> drawn = draw.draw(Map.of("VILLAGER", 5, "WEREWOLF", 2, "SOLO", 1), ROLES);

            assertThat(count(drawn, "VILLAGER")).isEqualTo(5);
            assertThat(count(drawn, "WEREWOLF")).isEqualTo(2);
            assertThat(count(drawn, "SOLO")).isEqualTo(1);
            drawn.forEach((role, players) -> {
                if (!Set.of("villager", "werewolf").contains(role)) {
                    assertThat(players).as(role).isEqualTo(1);
                }
            });
            seen.addAll(drawn.keySet());
        }
        assertThat(seen).isEqualTo(TEAM_OF.keySet());
    }

    @Test
    void theSoloRolesAreDrawnAgainOnlyOnceTheyAllWere() {
        assertThat(draw.draw(Map.of("SOLO", 4), ROLES)).isEqualTo(Map.of("kira", 2, "assassin", 2));
    }

    @Test
    void anEmptyTeamGetsNothingAndAnUnknownOneIsRefused() {
        assertThat(draw.draw(Map.of("SOLO", 0, "OTHER", 0), ROLES)).isEmpty();
        assertThatThrownBy(() -> draw.draw(Map.of("OTHER", 1), ROLES)).isInstanceOf(IllegalArgumentException.class);
    }
}
