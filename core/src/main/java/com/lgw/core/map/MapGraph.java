package com.lgw.core.map;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Undirected, unweighted, connected graph of the places of a map. Immutable.
 */
public final class MapGraph {

    private final Map<String, MapNode> nodes;
    private final Map<String, Set<String>> adjacency;
    private final List<Edge> edges;

    /**
     * An undirected edge. {@code first} and {@code second} are kept in declaration order.
     */
    public record Edge(String first, String second) {
    }

    private MapGraph(Map<String, MapNode> nodes, Map<String, Set<String>> adjacency, List<Edge> edges) {
        this.nodes = nodes;
        this.adjacency = adjacency;
        this.edges = edges;
    }

    /**
     * Builds a graph and checks it: at least one node, unique non-blank names, positive capacities,
     * edges between two distinct existing nodes, no duplicate edge, connected.
     */
    public static MapGraph of(List<MapNode> nodeList, List<Edge> edgeList) throws InvalidMapException {
        if (nodeList == null || nodeList.isEmpty()) {
            throw new InvalidMapException("a map needs at least one node");
        }
        Map<String, MapNode> nodes = new LinkedHashMap<>();
        Map<String, Set<String>> adjacency = new LinkedHashMap<>();
        for (MapNode node : nodeList) {
            if (node == null || node.name() == null || node.name().isBlank()) {
                throw new InvalidMapException("a node has no name");
            }
            if (node.capacity() < 1) {
                throw new InvalidMapException("node " + node.name() + " must have a positive capacity");
            }
            if (nodes.putIfAbsent(node.name(), node) != null) {
                throw new InvalidMapException("duplicate node: " + node.name());
            }
            adjacency.put(node.name(), new LinkedHashSet<>());
        }
        List<Edge> edges = edgeList == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(edgeList));
        for (Edge edge : edges) {
            checkEdge(edge, nodes, adjacency);
            adjacency.get(edge.first()).add(edge.second());
            adjacency.get(edge.second()).add(edge.first());
        }
        Map<String, Set<String>> frozen = new LinkedHashMap<>();
        adjacency.forEach((name, neighbours) -> frozen.put(name, Collections.unmodifiableSet(neighbours)));
        MapGraph graph = new MapGraph(Collections.unmodifiableMap(nodes), Collections.unmodifiableMap(frozen), edges);
        if (!graph.isConnected()) {
            throw new InvalidMapException("the map graph must be connected");
        }
        return graph;
    }

    private static void checkEdge(Edge edge, Map<String, MapNode> nodes, Map<String, Set<String>> adjacency)
            throws InvalidMapException {
        if (edge == null) {
            throw new InvalidMapException("an edge is missing");
        }
        for (String end : new String[]{edge.first(), edge.second()}) {
            if (!nodes.containsKey(end)) {
                throw new InvalidMapException("edge " + edge.first() + " - " + edge.second()
                        + " references an unknown node: " + end);
            }
        }
        if (edge.first().equals(edge.second())) {
            throw new InvalidMapException("node " + edge.first() + " cannot be linked to itself");
        }
        if (adjacency.get(edge.first()).contains(edge.second())) {
            throw new InvalidMapException("duplicate edge: " + edge.first() + " - " + edge.second());
        }
    }

    private boolean isConnected() {
        String start = nodes.keySet().iterator().next();
        Set<String> visited = new HashSet<>();
        Deque<String> toVisit = new ArrayDeque<>();
        toVisit.add(start);
        visited.add(start);
        while (!toVisit.isEmpty()) {
            for (String neighbour : adjacency.get(toVisit.poll())) {
                if (visited.add(neighbour)) {
                    toVisit.add(neighbour);
                }
            }
        }
        return visited.size() == nodes.size();
    }

    /**
     * @return the nodes, in declaration order
     */
    public List<MapNode> nodes() {
        return List.copyOf(nodes.values());
    }

    /**
     * @return the edges, in declaration order
     */
    public List<Edge> edges() {
        return edges;
    }

    public Optional<MapNode> node(String name) {
        return Optional.ofNullable(nodes.get(name));
    }

    public boolean contains(String name) {
        return nodes.containsKey(name);
    }

    /**
     * @return the places directly reachable from {@code name} (empty for an unknown node)
     */
    public Set<String> neighbours(String name) {
        return adjacency.getOrDefault(name, Set.of());
    }

    public boolean areAdjacent(String from, String to) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        return neighbours(from).contains(to);
    }
}
