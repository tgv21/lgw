package com.lgw.core.protocol;

import java.util.List;

/**
 * {@code MAP_LIST}: summary of every map set, sorted by name.
 *
 * @param maps the map sets
 */
public record MapListMessage(List<MapSummary> maps) implements OutgoingMessage {

    /**
     * @param name         name to use in {@code CREATE_GAME}
     * @param description  free text
     * @param playerCounts numbers of players the map supports, sorted
     */
    public record MapSummary(String name, String description, List<Integer> playerCounts) {
    }
}
