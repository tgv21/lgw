package com.lgw.core.map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapDefinitionTest {

    private MapGraph graph;

    @BeforeEach
    void setUp() throws InvalidMapException {
        // a (2) — b (1)
        graph = MapGraph.of(List.of(new MapNode("a", 2), new MapNode("b", 1)), List.of(new MapGraph.Edge("a", "b")));
    }

    private void assertInvalid(String expected, Map<Integer, List<String>> spawns) {
        InvalidMapException error = assertThrows(InvalidMapException.class,
                () -> MapDefinition.of("duo", "", graph, spawns));
        assertEquals(expected, error.getMessage());
    }

    @Test
    void exposesItsContent() throws InvalidMapException {
        Map<Integer, List<String>> spawns = new HashMap<>();
        spawns.put(3, List.of("a", "a", "b"));
        spawns.put(2, List.of("a", "b"));

        MapDefinition map = MapDefinition.of("duo", "two places", graph, spawns);

        assertEquals("duo", map.name());
        assertEquals("two places", map.description());
        assertEquals(graph, map.graph());
        assertEquals(List.of(2, 3), List.copyOf(map.supportedPlayerCounts()), "sorted");
        assertEquals(List.of(2, 3), List.copyOf(map.spawns().keySet()));
        assertTrue(map.supports(2));
        assertFalse(map.supports(4));
        assertEquals(Optional.of(List.of("a", "a", "b")), map.spawnsFor(3));
        assertEquals(Optional.empty(), map.spawnsFor(1));
        assertTrue(map.toString().contains("duo"));
    }

    @Test
    void defaultsToAnEmptyDescription() throws InvalidMapException {
        assertEquals("", MapDefinition.of("duo", null, graph, Map.of(1, List.of("a"))).description());
    }

    @Test
    void isImmutable() throws InvalidMapException {
        List<String> spawns = new ArrayList<>(List.of("a", "b"));
        Map<Integer, List<String>> all = new TreeMap<>(Map.of(2, spawns));
        MapDefinition map = MapDefinition.of("duo", "", graph, all);
        spawns.add("b");
        all.put(1, List.of("a"));

        assertEquals(Set.of(2), map.supportedPlayerCounts());
        assertEquals(List.of("a", "b"), map.spawnsFor(2).orElseThrow());
        assertThrows(UnsupportedOperationException.class, () -> map.spawns().put(5, List.of()));
    }

    @Test
    void requiresANameAndAGraph() {
        assertThrows(InvalidMapException.class, () -> MapDefinition.of(null, "", graph, Map.of(1, List.of("a"))));
        assertThrows(InvalidMapException.class, () -> MapDefinition.of(" ", "", graph, Map.of(1, List.of("a"))));
        assertThrows(NullPointerException.class, () -> MapDefinition.of("duo", "", null, Map.of(1, List.of("a"))));
    }

    @Test
    void requiresSpawnPoints() {
        assertInvalid("map duo has no spawn points", Map.of());
        assertInvalid("map duo has no spawn points", null);
    }

    @Test
    void rejectsInvalidPlayerCounts() {
        assertInvalid("map duo: invalid player count 0", Map.of(0, List.of()));
        Map<Integer, List<String>> nullKey = new HashMap<>();
        nullKey.put(null, List.of("a"));
        assertInvalid("map duo: invalid player count null", nullKey);
    }

    @Test
    void requiresOneSpawnPointPerPlayer() {
        assertInvalid("map duo: 2 players need exactly 2 spawn points, got 1", Map.of(2, List.of("a")));
        assertInvalid("map duo: 1 players need exactly 1 spawn points, got 2", Map.of(1, List.of("a", "b")));
        Map<Integer, List<String>> nullList = new HashMap<>();
        nullList.put(2, null);
        assertInvalid("map duo: 2 players need exactly 2 spawn points, got 0", nullList);
    }

    @Test
    void rejectsUnknownSpawnPoints() {
        assertInvalid("map duo: unknown spawn point z for 2 players", Map.of(2, List.of("a", "z")));
    }

    @Test
    void rejectsSpawnPointsOverCapacity() {
        assertInvalid("map duo: spawn point b exceeds its capacity (1) for 2 players", Map.of(2, List.of("b", "b")));
        assertInvalid("map duo: spawn point a exceeds its capacity (2) for 3 players", Map.of(3, List.of("a", "a", "a")));
    }
}
