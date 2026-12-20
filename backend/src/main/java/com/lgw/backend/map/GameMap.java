package com.lgw.backend.map;

import com.lgw.backend.core.protocol.CoreEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A map set, as stored by the backend and sent to the frontend: a graph of places where the players move.
 *
 * @param name         name of the map set, to give when creating a game
 * @param description  free text
 * @param playerCounts numbers of players the map supports, sorted
 * @param nodes        places of the map, each with its capacity (players on it at once)
 * @param edges        undirected links between places, each one a pair of place names
 * @param spawns       starting places per supported player count
 */
public record GameMap(
        String name,
        String description,
        List<Integer> playerCounts,
        List<Node> nodes,
        List<List<String>> edges,
        Map<Integer, List<String>> spawns) {

    public GameMap {
        playerCounts = List.copyOf(playerCounts);
        nodes = List.copyOf(nodes);
        edges = edges.stream().map(List::copyOf).toList();
        spawns = immutableCopy(spawns);
    }

    /**
     * @param name     name of the place
     * @param capacity maximum number of players on the place at once
     */
    public record Node(String name, int capacity) {
    }

    /** Builds the stored map from the core's {@code MAP_DETAILS}. */
    public static GameMap from(CoreEvent.MapDetails details) {
        Map<Integer, List<String>> spawns = details.spawns() == null ? Map.of() : details.spawns();
        return new GameMap(
                details.name(),
                details.description(),
                new ArrayList<>(new TreeMap<>(spawns).keySet()),
                details.nodes() == null ? List.of()
                        : details.nodes().stream().map(node -> new Node(node.name(), node.capacity())).toList(),
                details.edges() == null ? List.of() : details.edges(),
                spawns);
    }

    /** Short form, for the list of maps. */
    public MapSummary summary() {
        return new MapSummary(name, description, playerCounts);
    }

    /**
     * @param name         name of the map set
     * @param description  free text
     * @param playerCounts numbers of players the map supports, sorted
     */
    public record MapSummary(String name, String description, List<Integer> playerCounts) {
    }

    private static Map<Integer, List<String>> immutableCopy(Map<Integer, List<String>> spawns) {
        Map<Integer, List<String>> copy = new LinkedHashMap<>();
        new TreeMap<>(spawns).forEach((count, places) -> copy.put(count, List.copyOf(places)));
        return java.util.Collections.unmodifiableMap(copy);
    }
}
