package com.lgw.core.map;

import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MapCatalogTest {

    private static MapDefinition named(String name) throws InvalidMapException {
        MapGraph graph = MapGraph.of(List.of(new MapNode("a", 1)), List.of());
        return MapDefinition.of(name, "", graph, Map.of(1, List.of("a")));
    }

    @Test
    void findsMapsByName() throws InvalidMapException {
        MapDefinition line = TestMaps.line();
        MapCatalog catalog = MapCatalog.of(List.of(line));

        assertEquals(Optional.of(line), catalog.find("line"));
        assertEquals(Optional.empty(), catalog.find("atlantis"));
        assertEquals(Optional.empty(), catalog.find(null));
        assertEquals(1, catalog.size());
    }

    @Test
    void listsMapsSortedByName() throws InvalidMapException {
        MapCatalog catalog = MapCatalog.of(List.of(named("zeta"), named("alpha"), named("mid")));

        assertEquals(List.of("alpha", "mid", "zeta"), catalog.all().stream().map(MapDefinition::name).toList());
    }

    @Test
    void mayBeEmpty() throws InvalidMapException {
        assertEquals(0, MapCatalog.of(List.of()).size());
    }

    @Test
    void rejectsDuplicateNames() throws InvalidMapException {
        List<MapDefinition> maps = List.of(named("twin"), named("twin"));

        InvalidMapException error = assertThrows(InvalidMapException.class, () -> MapCatalog.of(maps));
        assertEquals("duplicate map name: twin", error.getMessage());
    }

    @Test
    void isImmutable() throws InvalidMapException {
        MapCatalog catalog = MapCatalog.of(List.of(named("a")));

        assertThrows(UnsupportedOperationException.class, () -> catalog.all().clear());
    }
}
