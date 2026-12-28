package com.lgw.core.application;

import com.lgw.core.map.InvalidMapException;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.protocol.MapDetailsMessage;
import com.lgw.core.protocol.MapListMessage;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MapViewsTest {

    @Test
    void summarisesEveryMap() {
        MapListMessage list = MapViews.list(TestMaps.bundled());

        assertEquals(List.of("hamlet", "village"), list.maps().stream().map(MapListMessage.MapSummary::name).toList());
        assertEquals(List.of(2, 3, 4), list.maps().getFirst().playerCounts());
        assertEquals(TestMaps.bundled().find("hamlet").orElseThrow().description(), list.maps().getFirst().description());
    }

    @Test
    void summarisesAnEmptyCatalog() throws InvalidMapException {
        assertEquals(new MapListMessage(List.of()), MapViews.list(MapCatalog.of(List.of())));
    }

    @Test
    void describesAMapCompletely() {
        MapDefinition line = TestMaps.line();

        MapDetailsMessage details = MapViews.details(line);

        assertEquals("line", details.name());
        assertEquals("test line", details.description());
        assertEquals(List.of(new MapDetailsMessage.Node("a", 10), new MapDetailsMessage.Node("b", 1),
                new MapDetailsMessage.Node("c", 10)), details.nodes());
        assertEquals(List.of(List.of("a", "b"), List.of("b", "c")), details.edges());
        assertEquals(line.spawns(), details.spawns());
        assertEquals(Map.entry(2, List.of("a", "a")), details.spawns().entrySet().iterator().next());
    }
}
