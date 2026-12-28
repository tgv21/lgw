package com.lgw.backend.lobby;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lgw.backend.role.GameRole;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** The compositions drawn from the weights of the roles. */
class BalancedDrawTest {

    private static final Map<String, String> TEAM_OF = Map.of("villager", "VILLAGER", "hunter", "VILLAGER",
            "witch", "VILLAGER", "seer", "VILLAGER", "werewolf", "WEREWOLF", "warwick", "WEREWOLF",
            "kira", "SOLO", "assassin", "SOLO");
    private static final List<GameRole> ROLES = TEAM_OF.entrySet().stream()
            .map(entry -> new GameRole(entry.getKey(), entry.getValue(), List.of())).toList();
    private static final Map<String, Integer> WEIGHTS = Map.of("villager", 1, "hunter", 4, "witch", 4, "seer", 6,
            "werewolf", -6, "warwick", -8, "kira", -2);

    private static BalancedDraw draw(Map<String, Integer> weights) {
        Map<String, BigDecimal> decimals = new HashMap<>();
        weights.forEach((role, weight) -> decimals.put(role, BigDecimal.valueOf(weight)));
        return new BalancedDraw(new CompositionProperties(decimals, BigDecimal.ONE, new BigDecimal("2.6"),
                new BigDecimal("0.1"), 4), new Random(42));
    }

    @Test
    void theWeightsAndTheToleranceMayBeDecimalAndAreSummedExactly() {
        CompositionProperties properties = new Binder(new MapConfigurationPropertySource(Map.of(
                "lgw.composition.weights.villager", "0.1", "lgw.composition.weights.werewolf", "-0.3",
                "lgw.composition.tolerance", "0.0")))
                .bind("lgw.composition", CompositionProperties.class).get();
        BalancedDraw draw = new BalancedDraw(properties, new Random(42));

        // With doubles, 3 x 0.1 - 0.3 is not 0.
        assertThat(draw.weight(Map.of("villager", 3, "werewolf", 1))).isEqualByComparingTo("0");
        assertThat(draw.draw(8, ROLES)).isEqualTo(Map.of("villager", 6, "werewolf", 2));
    }

    private static int count(Map<String, Integer> drawn, String team) {
        return drawn.entrySet().stream().filter(entry -> TEAM_OF.get(entry.getKey()).equals(team))
                .mapToInt(Map.Entry::getValue).sum();
    }

    @Test
    void theCompositionsAreBalancedAndVaried() {
        BalancedDraw draw = draw(WEIGHTS);
        for (int players = 3; players <= 12; players++) {
            Set<Map<String, Integer>> seen = new HashSet<>();
            for (int i = 0; i < 100; i++) {
                Map<String, Integer> drawn = draw.draw(players, ROLES);

                assertThat(drawn.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(players);
                assertThat(draw.weight(drawn)).as("%s", drawn).isBetween(BigDecimal.ONE.negate(), BigDecimal.ONE);
                assertThat(count(drawn, "WEREWOLF")).isBetween(1, Math.max(1, (int) (players / 2.6)));
                assertThat(count(drawn, "SOLO")).isBetween(0, players / 4);
                assertThat(count(drawn, "VILLAGER")).isPositive();
                seen.add(drawn);
            }
            assertThat(seen).as("%d players", players).hasSizeGreaterThan(1);
        }
    }

    @Test
    void theOnlyWerewolfOfASmallGameIsAnyOfThemAsLikely() {
        BalancedDraw draw = draw(WEIGHTS);
        int warwicks = 0;
        for (int i = 0; i < 2000; i++) {
            Map<String, Integer> drawn = draw.draw(5, ROLES);
            assertThat(count(drawn, "WEREWOLF")).isEqualTo(1);
            warwicks += drawn.getOrDefault("warwick", 0);
        }
        assertThat(warwicks).isBetween(900, 1100);
    }

    @Test
    void theMorePlayersTheMoreSolos() {
        BalancedDraw draw = draw(WEIGHTS);
        double previous = 0;
        for (int players : new int[] {4, 8, 12, 16}) {
            int solos = 0;
            for (int i = 0; i < 2000; i++) {
                solos += count(draw.draw(players, ROLES), "SOLO");
            }
            assertThat(solos / 2000.0).as("%d players", players).isGreaterThan(previous);
            previous = solos / 2000.0;
        }
    }

    @Test
    void aRoleWithoutAWeightIsNeverDrawn() {
        BalancedDraw draw = draw(WEIGHTS);
        for (int i = 0; i < 200; i++) {
            assertThat(draw.draw(10, ROLES)).doesNotContainKey("assassin");
        }
    }

    @Test
    void theClosestCompositionIsTakenWhenNoneIsWithinTheTolerance() {
        // Two players: a villager of 1 or 3 against a werewolf of -10.
        assertThat(draw(Map.of("villager", 1, "witch", 3, "werewolf", -10)).draw(2, ROLES))
                .isEqualTo(Map.of("witch", 1, "werewolf", 1));
    }

    @Test
    void bothSidesNeedAWeightedRole() {
        BalancedDraw withoutWerewolf = draw(Map.of("villager", 1, "kira", -4, "unknown", -6));

        assertThat(withoutWerewolf.isPossible(ROLES)).isFalse();
        assertThatThrownBy(() -> withoutWerewolf.draw(5, ROLES)).isInstanceOf(IllegalArgumentException.class);
        assertThat(draw(WEIGHTS).isPossible(ROLES)).isTrue();
        assertThatThrownBy(() -> draw(WEIGHTS).draw(1, ROLES)).isInstanceOf(IllegalArgumentException.class);
    }
}
