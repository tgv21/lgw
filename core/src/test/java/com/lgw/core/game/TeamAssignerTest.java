package com.lgw.core.game;

import com.lgw.core.config.GameConfiguration;
import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeamAssignerTest {

    private static final List<PlayerId> FIVE_PLAYERS =
            IntStream.rangeClosed(1, 5).mapToObj(i -> PlayerId.of("p" + i)).toList();

    private static GameConfiguration configuration(int villagers, int werewolves) {
        Map<Team, Integer> teams = new LinkedHashMap<>();
        teams.put(Team.VILLAGER, villagers);
        teams.put(Team.WEREWOLF, werewolves);
        return new GameConfiguration(GameId.of("g1"), "line", FIVE_PLAYERS, teams);
    }

    private static long count(Map<PlayerId, Team> assignments, Team team) {
        return assignments.values().stream().filter(t -> t == team).count();
    }

    @RepeatedTest(20)
    void followsTheTeamComposition() {
        Map<PlayerId, Team> assignments = new TeamAssigner(new Random()).assign(configuration(3, 2));

        assertEquals(5, assignments.size());
        assertEquals(3, count(assignments, Team.VILLAGER));
        assertEquals(2, count(assignments, Team.WEREWOLF));
    }

    @Test
    void assignsEveryPlayerInConfigurationOrder() {
        Map<PlayerId, Team> assignments = new TeamAssigner(new Random(1)).assign(configuration(3, 2));

        assertEquals(FIVE_PLAYERS, List.copyOf(assignments.keySet()));
    }

    @Test
    void isDeterministicForAGivenSeed() {
        Map<PlayerId, Team> first = new TeamAssigner(new Random(42)).assign(configuration(3, 2));
        Map<PlayerId, Team> second = new TeamAssigner(new Random(42)).assign(configuration(3, 2));

        assertEquals(first, second);
    }

    @Test
    void shufflesTheTeams() {
        Set<Map<PlayerId, Team>> distinct = new HashSet<>();
        Set<PlayerId> everBeenWerewolf = new HashSet<>();
        TeamAssigner assigner = new TeamAssigner(new Random(7));
        for (int i = 0; i < 500; i++) {
            Map<PlayerId, Team> assignments = assigner.assign(configuration(3, 2));
            distinct.add(assignments);
            assignments.forEach((player, team) -> {
                if (team == Team.WEREWOLF) {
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
        Map<PlayerId, Team> assignments = new TeamAssigner(new Random()).assign(configuration(3, 2));

        assertThrows(UnsupportedOperationException.class, () -> assignments.put(PlayerId.of("x"), Team.VILLAGER));
    }

    @Test
    void refusesACompositionThatDoesNotMatchThePlayers() {
        TeamAssigner assigner = new TeamAssigner(new Random());

        assertThrows(IllegalArgumentException.class, () -> assigner.assign(configuration(1, 1)));
    }

    @Test
    void requiresARandomGenerator() {
        assertThrows(NullPointerException.class, () -> new TeamAssigner(null));
    }

    @Test
    void handlesEveryTeamOfTheComposition() {
        Map<PlayerId, Team> assignments = new TeamAssigner(new Random()).assign(configuration(4, 1));

        assertTrue(assignments.containsValue(Team.VILLAGER));
        assertEquals(1, count(assignments, Team.WEREWOLF));
    }
}
