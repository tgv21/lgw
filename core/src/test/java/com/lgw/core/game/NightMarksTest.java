package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NightMarksTest {

    private static final PlayerId P1 = PlayerId.of("p1");
    private static final PlayerId P2 = PlayerId.of("p2");
    private static final PlayerId P3 = PlayerId.of("p3");
    private static final List<PlayerId> ORDER = List.of(P1, P2, P3);

    private NightMarks marks;

    @BeforeEach
    void setUp() {
        marks = new NightMarks();
    }

    @Test
    void listsTheMarkersOfEachTargetInPlayerOrder() {
        marks.mark(P3, P2);
        marks.mark(P1, P2);
        marks.mark(P1, P3);

        Map<PlayerId, List<PlayerId>> byTarget = marks.byTarget(player -> true, ORDER);

        assertEquals(Map.of(P2, List.of(P1, P3), P3, List.of(P1)), byTarget);
        assertEquals(List.of(P2, P3), List.copyOf(byTarget.keySet()));
    }

    @Test
    void aMarkerMarksEachTargetOnce() {
        assertTrue(marks.mark(P1, P2));
        assertFalse(marks.mark(P1, P2));

        assertEquals(Map.of(P2, List.of(P1)), marks.byTarget(player -> true, ORDER));
    }

    @Test
    void ignoresMarksOfOrOnPlayersWhoNoLongerCount() {
        marks.mark(P1, P3);
        marks.mark(P2, P1);
        marks.mark(P3, P2);

        // P2 no longer counts: neither its mark (on P1) nor the mark on it (from P3).
        assertEquals(Map.of(P3, List.of(P1)), marks.byTarget(player -> !player.equals(P2), ORDER));
    }

    @Test
    void clearRemovesEveryMark() {
        marks.mark(P1, P2);

        marks.clear();

        assertEquals(Map.of(), marks.byTarget(player -> true, ORDER));
        assertTrue(marks.mark(P1, P2), "the same mark is possible again");
    }

    @Test
    void theMostMarkedPlayerWins() {
        Map<PlayerId, List<PlayerId>> byTarget = new LinkedHashMap<>();
        byTarget.put(P1, List.of(P2));
        byTarget.put(P3, List.of(P1, P2));

        assertEquals(Optional.of(P3), NightMarks.mostMarked(byTarget, failingRandom()));
    }

    @Test
    void aTieIsDrawnAmongTheTiedPlayersOnly() {
        Map<PlayerId, List<PlayerId>> byTarget = new LinkedHashMap<>();
        byTarget.put(P1, List.of(P2, P3));
        byTarget.put(P2, List.of(P1));
        byTarget.put(P3, List.of(P1, P2));

        assertEquals(Optional.of(P1), NightMarks.mostMarked(byTarget, fixed(0, 2)));
        assertEquals(Optional.of(P3), NightMarks.mostMarked(byTarget, fixed(1, 2)));
    }

    @Test
    void nobodyWithoutMarks() {
        assertEquals(Optional.empty(), NightMarks.mostMarked(Map.of(), failingRandom()));
    }

    @Test
    void requiresAMarkerAndATarget() {
        assertThrows(NullPointerException.class, () -> marks.mark(null, P1));
        assertThrows(NullPointerException.class, () -> marks.mark(P1, null));
    }

    /** Fails if a draw is made: there must be no draw without a tie. */
    private static RandomGenerator failingRandom() {
        return () -> {
            throw new AssertionError("no draw expected");
        };
    }

    /** Returns {@code index}, checking that the draw is among {@code expectedBound} players. */
    private static RandomGenerator fixed(int index, int expectedBound) {
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                throw new UnsupportedOperationException();
            }

            @Override
            public int nextInt(int bound) {
                assertEquals(expectedBound, bound);
                return index;
            }
        };
    }

    @Test
    void forgetsTheMarksOfAPlayerAndTheMarksOnThem() {
        marks.mark(P1, P2);
        marks.mark(P1, P3);
        marks.mark(P2, P3);
        marks.mark(P3, P2);

        marks.forget(P2);

        assertEquals(Map.of(P3, List.of(P1)), marks.byTarget(player -> true, ORDER));
        assertTrue(marks.mark(P2, P3), "a forgotten mark may be made again");
    }
}
