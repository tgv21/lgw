package com.lgw.core.map;

import com.lgw.core.domain.PlayerId;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Randomly places the players on the spawn points the map defines for their number.
 */
public final class SpawnAssigner {

    private final RandomGenerator random;

    public SpawnAssigner(RandomGenerator random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    /**
     * @return the starting place of each player, in the order of {@code players}
     * @throws IllegalArgumentException if the map does not support this number of players
     */
    public Map<PlayerId, String> assign(MapDefinition map, List<PlayerId> players) {
        List<String> spawns = new ArrayList<>(map.spawnsFor(players.size()).orElseThrow(() ->
                new IllegalArgumentException("map " + map.name() + " does not support " + players.size() + " players")));
        Collections.shuffle(spawns, random);
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        for (int i = 0; i < players.size(); i++) {
            positions.put(players.get(i), spawns.get(i));
        }
        return Collections.unmodifiableMap(positions);
    }
}
