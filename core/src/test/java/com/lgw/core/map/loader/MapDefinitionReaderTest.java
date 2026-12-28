package com.lgw.core.map.loader;

import com.lgw.core.map.InvalidMapException;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.map.MapGraph;
import com.lgw.core.map.MapNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapDefinitionReaderTest {

    private final MapDefinitionReader reader = new MapDefinitionReader();

    private static InputStream json(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    private MapDefinition read(String content) throws InvalidMapException {
        return reader.read(json(content));
    }

    @Test
    void readsAMapSet() throws InvalidMapException {
        MapDefinition map = read("""
                {"name": "duo", "description": "two places",
                 "nodes": [{"name": "a", "capacity": 2}, {"name": "b", "capacity": 1}],
                 "edges": [["a", "b"]],
                 "spawns": {"2": ["a", "b"], "3": ["a", "a", "b"]}}""");

        assertEquals("duo", map.name());
        assertEquals("two places", map.description());
        assertEquals(List.of(new MapNode("a", 2), new MapNode("b", 1)), map.graph().nodes());
        assertEquals(List.of(new MapGraph.Edge("a", "b")), map.graph().edges());
        assertEquals(List.of(2, 3), List.copyOf(map.supportedPlayerCounts()));
        assertEquals(List.of("a", "a", "b"), map.spawnsFor(3).orElseThrow());
    }

    @Test
    void reportsStructuralErrorsOfTheMap() {
        InvalidMapException error = assertThrows(InvalidMapException.class, () -> read("""
                {"name": "duo", "nodes": [{"name": "a", "capacity": 1}, {"name": "b", "capacity": 1}],
                 "edges": [], "spawns": {"2": ["a", "b"]}}"""));

        assertEquals("the map graph must be connected", error.getMessage());
    }

    @Test
    void refusesEdgesThatAreNotPairs() {
        InvalidMapException error = assertThrows(InvalidMapException.class, () -> read("""
                {"name": "duo", "nodes": [{"name": "a", "capacity": 1}, {"name": "b", "capacity": 1}],
                 "edges": [["a", "b", "a"]], "spawns": {"2": ["a", "b"]}}"""));

        assertEquals("map duo: an edge must link exactly 2 nodes: [a, b, a]", error.getMessage());
    }

    @Test
    void refusesANodeWithoutCapacity() {
        InvalidMapException error = assertThrows(InvalidMapException.class, () -> read("""
                {"name": "solo", "nodes": [{"name": "a"}], "edges": [], "spawns": {"1": ["a"]}}"""));

        assertEquals("node a must have a positive capacity", error.getMessage());

        InvalidMapException nullCapacity = assertThrows(InvalidMapException.class, () -> read(
                "{\"name\": \"solo\", \"nodes\": [{\"name\": \"a\", \"capacity\": null}], "
                        + "\"edges\": [], \"spawns\": {\"1\": [\"a\"]}}"));
        assertEquals("node a must have a positive capacity", nullCapacity.getMessage());
    }

    @Test
    void refusesMissingSections() {
        assertThrows(InvalidMapException.class, () -> read("{\"name\": \"solo\"}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "not json",
            "[1, 2]",
            "{\"name\": \"solo\", \"nodes\": [{\"name\": \"a\", \"capacity\": 1}], \"spawns\": {\"1\": [\"a\"]}, \"typo\": 1}",
            "{\"name\": \"solo\", \"nodes\": [{\"name\": \"a\", \"capacity\": 1}], \"spawns\": {\"one\": [\"a\"]}}"
    })
    void refusesMalformedFiles(String content) {
        InvalidMapException error = assertThrows(InvalidMapException.class, () -> read(content));
        assertTrue(error.getMessage().startsWith("malformed map file") || error.getMessage().equals("empty map file"),
                error.getMessage());
    }

    @Test
    void refusesAnEmptyDocument() {
        InvalidMapException error = assertThrows(InvalidMapException.class, () -> read("null"));
        assertEquals("empty map file", error.getMessage());
    }
}
