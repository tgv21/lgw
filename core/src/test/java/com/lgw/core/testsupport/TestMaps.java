package com.lgw.core.testsupport;

import com.lgw.core.map.InvalidMapException;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.map.MapGraph;
import com.lgw.core.map.MapNode;
import com.lgw.core.map.loader.MapCatalogLoader;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Small maps for tests.
 */
public final class TestMaps {

    /** Name of the {@link #line()} map. */
    public static final String LINE = "line";

    private TestMaps() {
    }

    /**
     * {@code a (10) — b (1) — c (10)}: every player spawns on {@code a}, 2 to 10 players.
     * {@code b} holds a single player; {@code a} and {@code c} are not adjacent.
     */
    public static MapDefinition line() {
        try {
            MapGraph graph = MapGraph.of(
                    List.of(new MapNode("a", 10), new MapNode("b", 1), new MapNode("c", 10)),
                    List.of(new MapGraph.Edge("a", "b"), new MapGraph.Edge("b", "c")));
            Map<Integer, List<String>> spawns = new TreeMap<>();
            for (int players = 2; players <= 10; players++) {
                spawns.put(players, Collections.nCopies(players, "a"));
            }
            return MapDefinition.of(LINE, "test line", graph, spawns);
        } catch (InvalidMapException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @return a catalog holding only {@link #line()}
     */
    public static MapCatalog catalog() {
        try {
            return MapCatalog.of(List.of(line()));
        } catch (InvalidMapException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @return the map sets bundled with the core
     */
    public static MapCatalog bundled() {
        try {
            return MapCatalogLoader.loadBundled();
        } catch (InvalidMapException e) {
            throw new IllegalStateException(e);
        }
    }
}
