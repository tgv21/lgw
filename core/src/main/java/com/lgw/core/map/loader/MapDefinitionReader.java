package com.lgw.core.map.loader;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.lgw.core.map.InvalidMapException;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.map.MapGraph;
import com.lgw.core.map.MapNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads a map set from its JSON file.
 *
 * <pre>{@code
 * {
 *   "name": "village",
 *   "description": "...",
 *   "nodes": [ {"name": "square", "capacity": 6}, ... ],
 *   "edges": [ ["square", "church"], ... ],
 *   "spawns": { "2": ["square", "church"], ... }
 * }
 * }</pre>
 *
 * Unknown fields are refused, to catch typos in the map files. Thread-safe.
 */
public final class MapDefinitionReader {

    record NodeFile(String name, Integer capacity) {
    }

    record MapFile(String name, String description, List<NodeFile> nodes, List<List<String>> edges,
                   Map<Integer, List<String>> spawns) {
    }

    private final ObjectReader reader = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
            .readerFor(MapFile.class);

    public MapDefinition read(InputStream json) throws InvalidMapException {
        MapFile file;
        try {
            file = reader.readValue(json);
        } catch (IOException e) {
            throw new InvalidMapException("malformed map file: " + e.getMessage(), e);
        }
        if (file == null) {
            throw new InvalidMapException("empty map file");
        }
        return toDefinition(file);
    }

    private static MapDefinition toDefinition(MapFile file) throws InvalidMapException {
        List<MapNode> nodes = new ArrayList<>();
        if (file.nodes() != null) {
            for (NodeFile node : file.nodes()) {
                // A missing capacity is reported by the graph as a non-positive one.
                nodes.add(node == null ? null
                        : new MapNode(node.name(), node.capacity() == null ? 0 : node.capacity()));
            }
        }
        List<MapGraph.Edge> edges = new ArrayList<>();
        if (file.edges() != null) {
            for (List<String> edge : file.edges()) {
                if (edge == null || edge.size() != 2) {
                    throw new InvalidMapException("map " + file.name() + ": an edge must link exactly 2 nodes: " + edge);
                }
                edges.add(new MapGraph.Edge(edge.get(0), edge.get(1)));
            }
        }
        return MapDefinition.of(file.name(), file.description(), MapGraph.of(nodes, edges), file.spawns());
    }
}
