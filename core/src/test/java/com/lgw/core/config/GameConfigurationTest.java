package com.lgw.core.config;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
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
    void keepsItsValues() {
        GameConfiguration configuration = new GameConfiguration(GameId.of("g1"), "village",
                List.of(PlayerId.of("p1")), Map.of("villager", 1), 30);

        assertEquals(GameId.of("g1"), configuration.gameId());
        assertEquals("village", configuration.mapName());
        assertEquals(List.of(PlayerId.of("p1")), configuration.players());
        assertEquals(Map.of("villager", 1), configuration.roleComposition());
        assertEquals(30, configuration.phaseDurationSeconds());
        assertNull(configuration.moveCooldownSeconds(), "the default one");
        assertEquals(5, new GameConfiguration(GameId.of("g1"), "village", List.of(PlayerId.of("p1")),
                Map.of("villager", 1), 30, 5).moveCooldownSeconds());
    }

    @Test
    void copiesItsCollectionsDefensively() {
        List<PlayerId> players = new ArrayList<>(List.of(PlayerId.of("p1"), PlayerId.of("p2")));
        Map<String, Integer> roles = new HashMap<>(Map.of("villager", 1, "werewolf", 1));

        GameConfiguration configuration = new GameConfiguration(GameId.of("g1"), "line", players, roles, 30);
        players.add(PlayerId.of("p3"));
        roles.put("villager", 2);

        assertEquals(2, configuration.players().size());
        assertEquals(1, configuration.roleComposition().get("villager"));
    }

    @Test
    void exposesUnmodifiableCollections() {
        GameConfiguration configuration = new GameConfiguration(GameId.of("g1"), "line",
                List.of(PlayerId.of("p1")), Map.of("villager", 1), 30);

        assertThrows(UnsupportedOperationException.class, () -> configuration.players().add(PlayerId.of("x")));
        assertThrows(UnsupportedOperationException.class, () -> configuration.roleComposition().put("werewolf", 1));
    }

    @Test
    void keepsMissingValuesForTheValidator() {
        GameConfiguration missing = new GameConfiguration(null, null, null, null, null);
        assertNull(missing.gameId());
        assertNull(missing.mapName());
        assertNull(missing.players());
        assertNull(missing.roleComposition());
        assertNull(missing.phaseDurationSeconds());

        Map<String, Integer> roles = new HashMap<>();
        roles.put(null, 1);
        GameConfiguration nullEntries = new GameConfiguration(GameId.of("g1"), "line",
                Arrays.asList(PlayerId.of("p1"), null), roles, 30);
        assertNull(nullEntries.players().get(1));
        assertEquals(1, nullEntries.roleComposition().get(null));
    }
}
