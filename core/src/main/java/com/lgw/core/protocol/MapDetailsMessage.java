package com.lgw.core.protocol;

import java.util.List;
import java.util.Map;

/**
 * {@code MAP_DETAILS}: full description of a map set.
 *
 * @param name        name of the map set
 * @param description free text
 * @param nodes       places of the map
 * @param edges       undirected links between places, each one a pair of place names
 * @param spawns      starting places per supported player count
 */
public record MapDetailsMessage(String name, String description, List<Node> nodes, List<List<String>> edges,
                                Map<Integer, List<String>> spawns) implements OutgoingMessage {

    /**
     * @param name     name of the place
     * @param capacity maximum number of players on the place at once
     */
    public record Node(String name, int capacity) {
    }
}
