package com.lgw.core.map.loader;

import com.lgw.core.map.InvalidMapException;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.MapDefinition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The map sets shipped in the core jar: they must all load (a broken file would prevent the core from
 * starting), and they must cover the player counts of a game.
 */
class BundledMapsTest {

    private static MapCatalog catalog;

    @BeforeAll
    static void load() throws InvalidMapException {
        catalog = MapCatalogLoader.loadBundled();
    }

    @Test
    void shipsTheExpectedMaps() {
        assertEquals(List.of("hamlet", "village"), catalog.all().stream().map(MapDefinition::name).toList());
    }

    @Test
    void hamletIsForSmallGames() {
        MapDefinition hamlet = catalog.find("hamlet").orElseThrow();

        assertEquals(List.of(2, 3, 4), List.copyOf(hamlet.supportedPlayerCounts()));
        assertEquals(4, hamlet.graph().nodes().size());
    }

    @Test
    void villageSupportsTwoToEightPlayers() {
        MapDefinition village = catalog.find("village").orElseThrow();

        assertEquals(IntStream.rangeClosed(2, 8).boxed().toList(), List.copyOf(village.supportedPlayerCounts()));
        assertEquals(8, village.graph().nodes().size());
    }

    @Test
    void everyMapIsDescribed() {
        catalog.all().forEach(map -> assertTrue(!map.description().isBlank(), map.name()));
    }

    @Test
    void everyMapStartsAtTwoPlayers() {
        catalog.all().forEach(map -> assertTrue(map.supports(2), map.name()));
    }
}
