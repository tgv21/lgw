package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RoleAssignerTest {

    private static final List<PlayerId> FIVE_PLAYERS =
            IntStream.rangeClosed(1, 5).mapToObj(i -> PlayerId.of("p" + i)).toList();

    private static Map<Role, Integer> composition(int villagers, int werewolves) {
        Map<Role, Integer> composition = new LinkedHashMap<>();
        composition.put(StandardRoles.VILLAGER, villagers);
        composition.put(StandardRoles.WEREWOLF, werewolves);
        return composition;
    }

    private static long count(Map<PlayerId, Role> assignments, Role role) {
        return assignments.values().stream().filter(r -> r == role).count();
    }

    @RepeatedTest(20)
    void followsTheComposition() {
        Map<PlayerId, Role> assignments = new RoleAssigner(new Random()).assign(FIVE_PLAYERS, composition(3, 2));

        assertEquals(5, assignments.size());
        assertEquals(3, count(assignments, StandardRoles.VILLAGER));
        assertEquals(2, count(assignments, StandardRoles.WEREWOLF));
    }

    @Test
    void assignsEveryPlayerInConfigurationOrder() {
        Map<PlayerId, Role> assignments = new RoleAssigner(new Random(1)).assign(FIVE_PLAYERS, composition(3, 2));

        assertEquals(FIVE_PLAYERS, List.copyOf(assignments.keySet()));
    }

    @Test
    void isDeterministicForAGivenSeed() {
        assertEquals(new RoleAssigner(new Random(42)).assign(FIVE_PLAYERS, composition(3, 2)),
                new RoleAssigner(new Random(42)).assign(FIVE_PLAYERS, composition(3, 2)));
    }

    @Test
    void shufflesTheRoles() {
        Set<Map<PlayerId, Role>> distinct = new HashSet<>();
        Set<PlayerId> everBeenWerewolf = new HashSet<>();
        RoleAssigner assigner = new RoleAssigner(new Random(7));
        for (int i = 0; i < 500; i++) {
            Map<PlayerId, Role> assignments = assigner.assign(FIVE_PLAYERS, composition(3, 2));
            distinct.add(assignments);
            assignments.forEach((player, role) -> {
                if (role == StandardRoles.WEREWOLF) {
                    everBeenWerewolf.add(player);
                }
            });
        }

        // C(5,2) = 10 possible distributions: all of them should show up in 500 draws.
        assertEquals(10, distinct.size());
        assertEquals(Set.copyOf(FIVE_PLAYERS), everBeenWerewolf);
    }

    @Test
    void returnsAnUnmodifiableMap() {
        Map<PlayerId, Role> assignments = new RoleAssigner(new Random()).assign(FIVE_PLAYERS, composition(3, 2));

        assertThrows(UnsupportedOperationException.class,
                () -> assignments.put(PlayerId.of("x"), StandardRoles.VILLAGER));
    }

    @Test
    void refusesACompositionThatDoesNotMatchThePlayers() {
        RoleAssigner assigner = new RoleAssigner(new Random());

        assertThrows(IllegalArgumentException.class, () -> assigner.assign(FIVE_PLAYERS, composition(1, 1)));
    }

    @Test
    void requiresARandomGenerator() {
        assertThrows(NullPointerException.class, () -> new RoleAssigner(null));
    }
}
