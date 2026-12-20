package com.lgw.core.config;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameConfigurationTest {

    @Test
    void copiesItsCollectionsDefensively() {
        List<PlayerId> players = new ArrayList<>(List.of(PlayerId.of("p1"), PlayerId.of("p2")));
        Map<Team, Integer> teams = new HashMap<>(Map.of(Team.VILLAGER, 1, Team.WEREWOLF, 1));

        GameConfiguration configuration = new GameConfiguration(GameId.of("g1"), "line", players, teams);
        players.add(PlayerId.of("p3"));
        teams.put(Team.VILLAGER, 2);

        assertEquals(2, configuration.players().size());
        assertEquals(1, configuration.teamComposition().get(Team.VILLAGER));
    }

    @Test
    void keepsTheMapName() {
        GameConfiguration configuration = new GameConfiguration(GameId.of("g1"), "village",
                List.of(PlayerId.of("p1")), Map.of(Team.VILLAGER, 1));

        assertEquals("village", configuration.mapName());
    }

    @Test
    void exposesUnmodifiableCollections() {
        GameConfiguration configuration = new GameConfiguration(GameId.of("g1"), "line",
                List.of(PlayerId.of("p1")), Map.of(Team.VILLAGER, 1));

        assertThrows(UnsupportedOperationException.class, () -> configuration.players().add(PlayerId.of("x")));
        assertThrows(UnsupportedOperationException.class,
                () -> configuration.teamComposition().put(Team.WEREWOLF, 1));
    }

    @Test
    void keepsMissingValuesForTheValidator() {
        GameConfiguration missing = new GameConfiguration(null, null, null, null);
        assertNull(missing.gameId());
        assertNull(missing.mapName());
        assertNull(missing.players());
        assertNull(missing.teamComposition());

        GameConfiguration nullEntries = new GameConfiguration(GameId.of("g1"), "line",
                Arrays.asList(PlayerId.of("p1"), null), new HashMap<>(Map.of(Team.VILLAGER, 1)));
        assertNull(nullEntries.players().get(1));
    }
}
