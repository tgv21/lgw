package com.lgw.core.map.loader;

import com.lgw.core.map.InvalidMapException;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.MapDefinition;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapCatalogLoaderTest {

    private final MapCatalogLoader loader = new MapCatalogLoader(getClass().getClassLoader());

    @Test
    void loadsEveryMapListedInTheIndex() throws InvalidMapException {
        MapCatalog catalog = loader.load("maps-test/valid");

        assertEquals(List.of("duo", "trio"), catalog.all().stream().map(MapDefinition::name).toList());
        assertEquals(List.of(2, 3), List.copyOf(catalog.find("trio").orElseThrow().supportedPlayerCounts()));
        assertEquals("", catalog.find("trio").orElseThrow().description());
    }

    @Test
    void namesTheFileOfAnInvalidMap() {
        InvalidMapException error = assertThrows(InvalidMapException.class, () -> loader.load("maps-test/broken"));

        assertEquals("maps-test/broken/broken.json: the map graph must be connected", error.getMessage());
    }

    @Test
    void refusesDuplicateMapNames() {
        InvalidMapException error = assertThrows(InvalidMapException.class, () -> loader.load("maps-test/duplicate"));

        assertEquals("duplicate map name: duo", error.getMessage());
    }

    @Test
    void refusesAMissingMapFile() {
        InvalidMapException error = assertThrows(InvalidMapException.class,
                () -> loader.load("maps-test/missing-file"));

        assertEquals("missing map resource: maps-test/missing-file/ghost.json", error.getMessage());
    }

    @Test
    void refusesAMissingIndex() {
        InvalidMapException error = assertThrows(InvalidMapException.class, () -> loader.load("maps-test/no-index"));

        assertTrue(error.getMessage().contains("maps-test/no-index/index.txt"), error.getMessage());
    }

    @Test
    void requiresAClassLoader() {
        assertThrows(NullPointerException.class, () -> new MapCatalogLoader(null));
    }
}
