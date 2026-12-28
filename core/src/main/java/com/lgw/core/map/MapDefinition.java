package com.lgw.core.map;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * A map set: the graph of a map and the spawn points of the players at the start of a game,
 * which depend on the number of players. Immutable.
 *
 * <p>For each supported player count {@code n}, the spawn list holds exactly {@code n} places (one per
 * player; a place may appear several times, within its capacity).
 */
public final class MapDefinition {

    private final String name;
    private final String description;
    private final MapGraph graph;
    private final Map<Integer, List<String>> spawns;

    private MapDefinition(String name, String description, MapGraph graph, Map<Integer, List<String>> spawns) {
        this.name = name;
        this.description = description;
        this.graph = graph;
        this.spawns = spawns;
    }

    /**
     * Builds a map set and checks its spawn points: at least one supported player count, each list
     * holds exactly that many existing places, never more players on a place than its capacity.
     */
    public static MapDefinition of(String name, String description, MapGraph graph, Map<Integer, List<String>> spawns)
            throws InvalidMapException {
        if (name == null || name.isBlank()) {
            throw new InvalidMapException("a map needs a name");
        }
        Objects.requireNonNull(graph, "graph");
        if (spawns == null || spawns.isEmpty()) {
            throw new InvalidMapException("map " + name + " has no spawn points");
        }
        Map<Integer, List<String>> checked = new TreeMap<>();
        for (Map.Entry<Integer, List<String>> entry : spawns.entrySet()) {
            checked.put(entry.getKey(), checkSpawns(name, graph, entry.getKey(), entry.getValue()));
        }
        return new MapDefinition(name, description == null ? "" : description, graph,
                Collections.unmodifiableMap(checked));
    }

    private static List<String> checkSpawns(String mapName, MapGraph graph, Integer playerCount, List<String> places)
            throws InvalidMapException {
        if (playerCount == null || playerCount < 1) {
            throw new InvalidMapException("map " + mapName + ": invalid player count " + playerCount);
        }
        if (places == null || places.size() != playerCount) {
            throw new InvalidMapException("map " + mapName + ": " + playerCount + " players need exactly "
                    + playerCount + " spawn points, got " + (places == null ? 0 : places.size()));
        }
        Map<String, Integer> occupancy = new HashMap<>();
        for (String place : places) {
            MapNode node = graph.node(place).orElseThrow(() -> new InvalidMapException(
                    "map " + mapName + ": unknown spawn point " + place + " for " + playerCount + " players"));
            int count = occupancy.merge(place, 1, Integer::sum);
            if (count > node.capacity()) {
                throw new InvalidMapException("map " + mapName + ": spawn point " + place + " exceeds its capacity ("
                        + node.capacity() + ") for " + playerCount + " players");
            }
        }
        return List.copyOf(places);
    }

    public String name() {
        return name;
    }

    public String description() {
        return description;
    }

    public MapGraph graph() {
        return graph;
    }

    /**
     * @return spawn points per supported player count, sorted by player count
     */
    public Map<Integer, List<String>> spawns() {
        return spawns;
    }

    /**
     * @return the player counts this map supports, sorted
     */
    public Set<Integer> supportedPlayerCounts() {
        return spawns.keySet();
    }

    public boolean supports(int playerCount) {
        return spawns.containsKey(playerCount);
    }

    public Optional<List<String>> spawnsFor(int playerCount) {
        return Optional.ofNullable(spawns.get(playerCount));
    }

    @Override
    public String toString() {
        return "MapDefinition[" + name + ", " + graph.nodes().size() + " nodes, players " + supportedPlayerCounts() + "]";
    }
}
