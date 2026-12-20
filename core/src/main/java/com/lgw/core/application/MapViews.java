package com.lgw.core.application;

import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.protocol.MapDetailsMessage;
import com.lgw.core.protocol.MapListMessage;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Converts map sets to their protocol form.
 */
public final class MapViews {

    private MapViews() {
    }

    public static MapListMessage list(MapCatalog catalog) {
        return new MapListMessage(catalog.all().stream()
                .map(map -> new MapListMessage.MapSummary(map.name(), map.description(),
                        List.copyOf(map.supportedPlayerCounts())))
                .toList());
    }

    public static MapDetailsMessage details(MapDefinition map) {
        List<MapDetailsMessage.Node> nodes = map.graph().nodes().stream()
                .map(node -> new MapDetailsMessage.Node(node.name(), node.capacity()))
                .toList();
        List<List<String>> edges = map.graph().edges().stream()
                .map(edge -> List.of(edge.first(), edge.second()))
                .toList();
        Map<Integer, List<String>> spawns = new LinkedHashMap<>(map.spawns());
        return new MapDetailsMessage(map.name(), map.description(), nodes, edges, spawns);
    }
}
