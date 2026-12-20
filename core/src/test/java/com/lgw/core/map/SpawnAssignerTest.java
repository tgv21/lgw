package com.lgw.core.map;

import com.lgw.core.domain.PlayerId;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnAssignerTest {

    private static final List<PlayerId> THREE = IntStream.rangeClosed(1, 3).mapToObj(i -> PlayerId.of("p" + i)).toList();

    private static MapDefinition triangle() throws InvalidMapException {
        MapGraph graph = MapGraph.of(
                List.of(new MapNode("x", 1), new MapNode("y", 1), new MapNode("z", 2)),
                List.of(new MapGraph.Edge("x", "y"), new MapGraph.Edge("y", "z"), new MapGraph.Edge("z", "x")));
        return MapDefinition.of("triangle", "", graph, Map.of(3, List.of("x", "y", "z"), 2, List.of("z", "z")));
    }

    @Test
    void usesExactlyTheSpawnPointsOfThePlayerCount() throws InvalidMapException {
        Map<PlayerId, String> positions = new SpawnAssigner(new Random()).assign(triangle(), THREE);

        assertEquals(THREE, List.copyOf(positions.keySet()));
        List<String> places = new ArrayList<>(positions.values());
        places.sort(null);
        assertEquals(List.of("x", "y", "z"), places);
    }

    @Test
    void handlesSharedSpawnPoints() throws InvalidMapException {
        Map<PlayerId, String> positions = new SpawnAssigner(new Random()).assign(triangle(), THREE.subList(0, 2));

        assertEquals(Map.of(PlayerId.of("p1"), "z", PlayerId.of("p2"), "z"), positions);
    }

    @Test
    void shufflesTheSpawnPoints() throws InvalidMapException {
        SpawnAssigner assigner = new SpawnAssigner(new Random(9));
        MapDefinition map = triangle();
        Set<Map<PlayerId, String>> distinct = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            distinct.add(assigner.assign(map, THREE));
        }

        assertEquals(6, distinct.size(), "3! permutations");
    }

    @Test
    void isDeterministicForAGivenSeed() throws InvalidMapException {
        assertEquals(new SpawnAssigner(new Random(4)).assign(triangle(), THREE),
                new SpawnAssigner(new Random(4)).assign(triangle(), THREE));
    }

    @Test
    void refusesAnUnsupportedPlayerCount() throws InvalidMapException {
        MapDefinition map = triangle();
        SpawnAssigner assigner = new SpawnAssigner(new Random());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> assigner.assign(map, List.of(PlayerId.of("solo"))));
        assertTrue(error.getMessage().contains("does not support 1 players"));
    }

    @Test
    void requiresARandomGenerator() {
        assertThrows(NullPointerException.class, () -> new SpawnAssigner(null));
    }
}
