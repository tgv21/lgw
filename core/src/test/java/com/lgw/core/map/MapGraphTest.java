package com.lgw.core.map;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapGraphTest {

    private static final MapNode A = new MapNode("a", 2);
    private static final MapNode B = new MapNode("b", 1);
    private static final MapNode C = new MapNode("c", 3);

    private static MapGraph.Edge edge(String first, String second) {
        return new MapGraph.Edge(first, second);
    }

    private static void assertInvalid(String expected, List<MapNode> nodes, List<MapGraph.Edge> edges) {
        InvalidMapException error = assertThrows(InvalidMapException.class, () -> MapGraph.of(nodes, edges));
        assertEquals(expected, error.getMessage());
    }

    @Test
    void buildsAnUndirectedGraph() throws InvalidMapException {
        MapGraph graph = MapGraph.of(List.of(A, B, C), List.of(edge("a", "b"), edge("b", "c")));

        assertTrue(graph.areAdjacent("a", "b"));
        assertTrue(graph.areAdjacent("b", "a"), "undirected");
        assertTrue(graph.areAdjacent("c", "b"));
        assertFalse(graph.areAdjacent("a", "c"));
        assertFalse(graph.areAdjacent("a", "a"));
        assertEquals(Set.of("a", "c"), graph.neighbours("b"));
    }

    @Test
    void keepsNodesAndEdgesInDeclarationOrder() throws InvalidMapException {
        MapGraph graph = MapGraph.of(List.of(C, A, B), List.of(edge("c", "a"), edge("a", "b")));

        assertEquals(List.of(C, A, B), graph.nodes());
        assertEquals(List.of(edge("c", "a"), edge("a", "b")), graph.edges());
    }

    @Test
    void looksUpNodes() throws InvalidMapException {
        MapGraph graph = MapGraph.of(List.of(A, B), List.of(edge("a", "b")));

        assertEquals(Optional.of(B), graph.node("b"));
        assertEquals(Optional.empty(), graph.node("z"));
        assertTrue(graph.contains("a"));
        assertFalse(graph.contains("z"));
        assertEquals(Set.of(), graph.neighbours("z"));
        assertFalse(graph.areAdjacent("z", "a"));
    }

    @Test
    void aSingleNodeIsConnected() throws InvalidMapException {
        MapGraph graph = MapGraph.of(List.of(A), List.of());

        assertEquals(Set.of(), graph.neighbours("a"));
        assertEquals(List.of(), MapGraph.of(List.of(A), null).edges());
    }

    @Test
    void isImmutable() throws InvalidMapException {
        List<MapNode> nodes = new ArrayList<>(List.of(A, B));
        List<MapGraph.Edge> edges = new ArrayList<>(List.of(edge("a", "b")));
        MapGraph graph = MapGraph.of(nodes, edges);
        nodes.add(C);
        edges.clear();

        assertEquals(2, graph.nodes().size());
        assertEquals(1, graph.edges().size());
        assertThrows(UnsupportedOperationException.class, () -> graph.neighbours("a").add("z"));
        assertThrows(UnsupportedOperationException.class, () -> graph.nodes().add(C));
    }

    @Test
    void rejectsAnEmptyGraph() {
        assertInvalid("a map needs at least one node", List.of(), List.of());
        assertInvalid("a map needs at least one node", null, List.of());
    }

    @Test
    void rejectsNamelessNodes() {
        assertInvalid("a node has no name", Arrays.asList(A, null), List.of());
        assertInvalid("a node has no name", List.of(new MapNode(null, 1)), List.of());
        assertInvalid("a node has no name", List.of(new MapNode(" ", 1)), List.of());
    }

    @Test
    void rejectsNonPositiveCapacities() {
        assertInvalid("node z must have a positive capacity", List.of(new MapNode("z", 0)), List.of());
        assertInvalid("node z must have a positive capacity", List.of(new MapNode("z", -2)), List.of());
    }

    @Test
    void rejectsDuplicateNodes() {
        assertInvalid("duplicate node: a", List.of(A, new MapNode("a", 5)), List.of());
    }

    @Test
    void rejectsEdgesToUnknownNodes() {
        assertInvalid("edge a - z references an unknown node: z", List.of(A, B), List.of(edge("a", "z")));
        assertInvalid("edge null - a references an unknown node: null", List.of(A), List.of(edge(null, "a")));
    }

    @Test
    void rejectsMissingEdges() {
        assertInvalid("an edge is missing", List.of(A, B), Arrays.asList(edge("a", "b"), null));
    }

    @Test
    void rejectsLoops() {
        assertInvalid("node a cannot be linked to itself", List.of(A, B), List.of(edge("a", "a"), edge("a", "b")));
    }

    @Test
    void rejectsDuplicateEdgesInBothDirections() {
        assertInvalid("duplicate edge: a - b", List.of(A, B), List.of(edge("a", "b"), edge("a", "b")));
        assertInvalid("duplicate edge: b - a", List.of(A, B), List.of(edge("a", "b"), edge("b", "a")));
    }

    @Test
    void rejectsADisconnectedGraph() {
        assertInvalid("the map graph must be connected", List.of(A, B, C), List.of(edge("a", "b")));
        assertInvalid("the map graph must be connected", List.of(A, B), List.of());
    }

    @Test
    void adjacencyRequiresNames() throws InvalidMapException {
        MapGraph graph = MapGraph.of(List.of(A), List.of());

        assertThrows(NullPointerException.class, () -> graph.areAdjacent(null, "a"));
        assertThrows(NullPointerException.class, () -> graph.areAdjacent("a", null));
    }
}
