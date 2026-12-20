package com.lgw.core.config;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ConfigurationValidatorTest {

    private final ConfigurationValidator validator = new ConfigurationValidator(TestMaps.catalog());

    private static List<PlayerId> players(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> PlayerId.of("p" + i)).toList();
    }

    private static Map<Team, Integer> teams(int villagers, int werewolves) {
        Map<Team, Integer> teams = new LinkedHashMap<>();
        teams.put(Team.VILLAGER, villagers);
        teams.put(Team.WEREWOLF, werewolves);
        return teams;
    }

    private void assertRejected(GameConfiguration configuration, String expectedReason) {
        InvalidConfigurationException error =
                assertThrows(InvalidConfigurationException.class, () -> validator.validate(configuration));
        assertEquals(expectedReason, error.getMessage());
    }

    @Test
    void acceptsTheReferenceConfiguration() {
        assertDoesNotThrow(() -> validator.validate(new GameConfiguration(GameId.of("g1"), "line", players(5), teams(3, 2))));
    }

    @Test
    void acceptsTheSmallestPossibleGame() {
        assertDoesNotThrow(() -> validator.validate(new GameConfiguration(GameId.of("g1"), "line", players(2), teams(1, 1))));
    }

    @Test
    void rejectsMissingConfiguration() {
        assertRejected(null, "configuration is missing");
    }

    @Test
    void rejectsMissingGameId() {
        assertRejected(new GameConfiguration(null, "line", players(5), teams(3, 2)), "game id is missing");
    }

    @Test
    void rejectsMissingPlayerList() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", null, teams(3, 2)), "player list is empty");
    }

    @Test
    void rejectsEmptyPlayerList() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", List.of(), teams(3, 2)), "player list is empty");
    }

    @Test
    void rejectsMissingPlayerId() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", Arrays.asList(PlayerId.of("p1"), null), teams(1, 1)),
                "player list contains a missing id");
    }

    @Test
    void rejectsDuplicatePlayers() {
        List<PlayerId> players = List.of(PlayerId.of("p1"), PlayerId.of("p2"), PlayerId.of("p1"));
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players, teams(2, 1)), "duplicate player id: p1");
    }

    @Test
    void rejectsMissingComposition() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(2), null), "team composition is empty");
    }

    @Test
    void rejectsEmptyComposition() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(2), Map.of()), "team composition is empty");
    }

    @Test
    void rejectsMissingTeam() {
        Map<Team, Integer> teams = new HashMap<>();
        teams.put(null, 1);
        teams.put(Team.WEREWOLF, 1);
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(2), teams),
                "team composition contains a missing team");
    }

    @Test
    void rejectsZeroCount() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(2), teams(2, 0)),
                "team WEREWOLF must have a positive player count");
    }

    @Test
    void rejectsNegativeCount() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(2), teams(-1, 3)),
                "team VILLAGER must have a positive player count");
    }

    @Test
    void rejectsMissingCount() {
        Map<Team, Integer> teams = new HashMap<>();
        teams.put(Team.VILLAGER, null);
        teams.put(Team.WEREWOLF, 1);
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(2), teams),
                "team VILLAGER must have a positive player count");
    }

    @Test
    void rejectsSingleTeamBecauseTheGameWouldAlreadyBeOver() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(3), Map.of(Team.VILLAGER, 3)),
                "at least 2 teams are required");
    }

    @Test
    void rejectsCompositionWithTooFewSlots() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(5), teams(2, 2)),
                "team composition accounts for 4 players but 5 players were provided");
    }

    @Test
    void rejectsCompositionWithTooManySlots() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(5), teams(4, 2)),
                "team composition accounts for 6 players but 5 players were provided");
    }

    @Test
    void rejectsMissingMap() {
        assertRejected(new GameConfiguration(GameId.of("g1"), null, players(5), teams(3, 2)), "map is missing");
        assertRejected(new GameConfiguration(GameId.of("g1"), " ", players(5), teams(3, 2)), "map is missing");
    }

    @Test
    void rejectsUnknownMap() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "atlantis", players(5), teams(3, 2)),
                "unknown map: atlantis");
    }

    @Test
    void rejectsAPlayerCountTheMapDoesNotSupport() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "line", players(11), teams(6, 5)),
                "map line does not support 11 players (supported: [2, 3, 4, 5, 6, 7, 8, 9, 10])");
    }

    @Test
    void checksTheTeamsBeforeTheMap() {
        assertRejected(new GameConfiguration(GameId.of("g1"), "atlantis", players(5), teams(2, 2)),
                "team composition accounts for 4 players but 5 players were provided");
    }

    @Test
    void requiresAMapCatalog() {
        assertThrows(NullPointerException.class, () -> new ConfigurationValidator(null));
    }
}
