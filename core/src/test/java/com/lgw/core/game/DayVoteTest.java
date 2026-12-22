package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DayVoteTest {

    private static final PlayerId P1 = PlayerId.of("p1");
    private static final PlayerId P2 = PlayerId.of("p2");
    private static final PlayerId P3 = PlayerId.of("p3");
    private static final List<PlayerId> ORDER = List.of(P1, P2, P3);

    private DayVote vote;

    @BeforeEach
    void setUp() {
        vote = new DayVote();
    }

    @Test
    void countsOneBallotPerVoter() {
        vote.cast(P1, P3);
        vote.cast(P2, P3);
        vote.cast(P3, P1);

        assertEquals(Map.of(P1, 1, P3, 2), vote.count(player -> true, ORDER));
        assertEquals(List.of(P1, P3), List.copyOf(vote.count(player -> true, ORDER).keySet()));
    }

    @Test
    void aNewBallotReplacesThePreviousOne() {
        vote.cast(P1, P2);
        vote.cast(P1, P3);

        assertEquals(Optional.of(P3), vote.ballotOf(P1));
        assertEquals(Map.of(P3, 1), vote.count(player -> true, ORDER));
    }

    @Test
    void ignoresBallotsOfOrAgainstPlayersWhoNoLongerCount() {
        vote.cast(P1, P3);
        vote.cast(P2, P1);
        vote.cast(P3, P2);

        // P2 no longer counts: neither its ballot (against P1) nor the ballot against it (from P3).
        assertEquals(Map.of(P3, 1), vote.count(player -> !player.equals(P2), ORDER));
    }

    @Test
    void clearRemovesEveryBallot() {
        vote.cast(P1, P2);

        vote.clear();

        assertEquals(Optional.empty(), vote.ballotOf(P1));
        assertEquals(Map.of(), vote.count(player -> true, ORDER));
    }

    @Test
    void theMostVotedPlayerMustBeAlone() {
        assertEquals(Optional.of(P2), DayVote.mostVoted(ordered(P1, 1, P2, 2)));
        assertEquals(Optional.empty(), DayVote.mostVoted(ordered(P1, 2, P2, 2)));
        assertEquals(Optional.empty(), DayVote.mostVoted(Map.of()));
        assertEquals(Optional.of(P1), DayVote.mostVoted(Map.of(P1, 1)));
    }

    @Test
    void requiresAVoterAndATarget() {
        assertThrows(NullPointerException.class, () -> vote.cast(null, P1));
        assertThrows(NullPointerException.class, () -> vote.cast(P1, null));
    }

    private static Map<PlayerId, Integer> ordered(PlayerId a, int countA, PlayerId b, int countB) {
        Map<PlayerId, Integer> votes = new LinkedHashMap<>();
        votes.put(a, countA);
        votes.put(b, countB);
        return votes;
    }

    @Test
    void forgetsTheBallotOfAPlayerAndTheBallotsAgainstThem() {
        vote.cast(P1, P2);
        vote.cast(P2, P3);
        vote.cast(P3, P2);

        vote.forget(P2);

        assertEquals(java.util.Optional.empty(), vote.ballotOf(P1));
        assertEquals(java.util.Optional.empty(), vote.ballotOf(P2));
        assertEquals(java.util.Optional.empty(), vote.ballotOf(P3));
        assertEquals(Map.of(), vote.count(player -> true, ORDER));
    }

    @Test
    void forgettingAPlayerKeepsTheOtherBallots() {
        vote.cast(P1, P3);
        vote.cast(P2, P1);

        vote.forget(P2);

        assertEquals(Map.of(P3, 1), vote.count(player -> true, ORDER));
    }
}
