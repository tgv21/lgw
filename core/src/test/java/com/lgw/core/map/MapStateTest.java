package com.lgw.core.map;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.testsupport.TestMaps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * On the test line map {@code a (10) — b (1) — c (10)}.
 */
class MapStateTest {

    private static final PlayerId P1 = PlayerId.of("p1");
    private static final PlayerId P2 = PlayerId.of("p2");

    private final MapGraph graph = TestMaps.line().graph();
    private MapState state;

    @BeforeEach
    void setUp() {
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        positions.put(P1, "a");
        positions.put(P2, "a");
        state = new MapState(graph, positions);
    }

    @Test
    void placesThePlayers() {
        assertEquals(Optional.of("a"), state.positionOf(P1));
        assertEquals(2, state.occupancy("a"));
        assertEquals(0, state.occupancy("b"));
        assertEquals(List.of(P1, P2), List.copyOf(state.positions().keySet()));
        assertEquals(graph, state.graph());
    }

    @Test
    void movesAPlayer() {
        state.move(P1, "b");

        assertEquals(Optional.of("b"), state.positionOf(P1));
        assertEquals(1, state.occupancy("a"));
        assertEquals(1, state.occupancy("b"));
    }

    @Test
    void knowsWhenAPlaceIsFull() {
        assertFalse(state.isFull("b"));
        state.move(P1, "b");

        assertTrue(state.isFull("b"));
        assertTrue(state.isFull("nowhere"), "unknown places accept nobody");
    }

    @Test
    void refusesToMoveIntoAFullOrUnknownPlace() {
        state.move(P1, "b");

        assertThrows(IllegalArgumentException.class, () -> state.move(P2, "b"));
        assertThrows(IllegalArgumentException.class, () -> state.move(P2, "nowhere"));
        assertEquals(Optional.of("a"), state.positionOf(P2));
    }

    @Test
    void refusesToMoveAPlayerWhoIsNotOnTheMap() {
        assertThrows(IllegalStateException.class, () -> state.move(PlayerId.of("ghost"), "b"));
    }

    @Test
    void removesAPlayer() {
        state.remove(P1);

        assertEquals(Optional.empty(), state.positionOf(P1));
        assertEquals(1, state.occupancy("a"));
        assertDoesNotThrow(() -> state.remove(P1), "idempotent");
        assertEquals(1, state.occupancy("a"));
    }

    @Test
    void positionsAreASnapshot() {
        Map<PlayerId, String> snapshot = state.positions();
        state.move(P1, "b");

        assertEquals("a", snapshot.get(P1));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.put(P1, "c"));
    }

    @Test
    void refusesInvalidStartingPositions() {
        assertThrows(IllegalArgumentException.class, () -> new MapState(graph, Map.of(P1, "nowhere")));
        assertThrows(IllegalArgumentException.class, () -> new MapState(graph, Map.of(P1, "b", P2, "b")));
        assertThrows(NullPointerException.class, () -> new MapState(null, Map.of()));
    }

    @Test
    void putsBackAPlayerWhoLeftTheMap() {
        state.remove(P1);

        state.add(P1, "c");

        assertEquals(Optional.of("c"), state.positionOf(P1));
        assertEquals(1, state.occupancy("a"));
        assertEquals(1, state.occupancy("c"));
    }

    @Test
    void refusesToAddAPlayerAlreadyOnTheMapOrOnAFullOrUnknownPlace() {
        assertThrows(IllegalStateException.class, () -> state.add(P1, "c"));
        PlayerId p3 = PlayerId.of("p3");
        state.move(P2, "b");
        assertThrows(IllegalArgumentException.class, () -> state.add(p3, "b"));
        assertThrows(IllegalArgumentException.class, () -> state.add(p3, "nowhere"));
        assertThrows(NullPointerException.class, () -> state.add(null, "a"));
        assertEquals(Optional.empty(), state.positionOf(p3));
    }
}
