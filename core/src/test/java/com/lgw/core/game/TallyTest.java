package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TallyTest {

    private static final PlayerId P1 = PlayerId.of("p1");
    private static final PlayerId P2 = PlayerId.of("p2");
    private static final PlayerId P3 = PlayerId.of("p3");

    @Test
    void leadersAreThePlayersWithTheHighestCountInOrder() {
        Map<PlayerId, Integer> counts = new LinkedHashMap<>();
        counts.put(P3, 2);
        counts.put(P1, 1);
        counts.put(P2, 2);

        assertEquals(List.of(P3, P2), Tally.leaders(counts));
    }

    @Test
    void aSingleLeader() {
        assertEquals(List.of(P1), Tally.leaders(Map.of(P1, 3, P2, 1)));
    }

    @Test
    void noLeaderWithoutCounts() {
        assertEquals(List.of(), Tally.leaders(Map.of()));
        assertEquals(List.of(), Tally.leaders(Map.of(P1, 0)));
    }
}
