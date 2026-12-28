package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.SkipPhaseEvent;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameSkipPhaseTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");

    private Game game;

    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, new MutableClock());
    }

    private EventOutcome skip(PlayerId player) {
        return game.apply(new SkipPhaseEvent(player, true));
    }

    @Test
    void thePhaseEndsAtOnceWhenEveryLivingPlayerWantsIt() {
        assertEquals(List.of(new GameUpdate.PhaseSkipVoted(V1, true)), skip(V1).updates());
        skip(V2);
        skip(V3);
        assertEquals(Phase.DAY, game.phase(), "one vote is missing");

        assertEquals(List.of(new GameUpdate.PhaseSkipVoted(W1, true),
                new GameUpdate.MayorElected(Map.of(), null), new GameUpdate.PhaseChanged(Phase.NIGHT, 1)),
                skip(W1).updates());
        assertEquals(Phase.NIGHT, game.phase());
    }

    @Test
    void votingTwiceCountsOnceAndAVoteCanBeWithdrawn() {
        skip(V1);
        assertTrue(skip(V1).accepted());
        skip(V2);
        skip(V3);
        assertEquals(List.of(new GameUpdate.PhaseSkipVoted(V1, false)),
                game.apply(new SkipPhaseEvent(V1, false)).updates());

        skip(W1);
        assertEquals(Phase.DAY, game.phase());
        skip(V1);
        assertEquals(Phase.NIGHT, game.phase());
    }

    @Test
    void theVotesOnlyLastOnePhase() {
        skip(V1);
        skip(V2);
        skip(V3);
        game.advancePhase();

        skip(W1);
        assertEquals(Phase.NIGHT, game.phase());
    }

    @Test
    void theDeadNeitherVoteNorCount() {
        game.apply(new KillPlayerEvent(V3));
        assertFalse(skip(V3).accepted());

        skip(V1);
        skip(V2);
        skip(W1);
        assertEquals(Phase.NIGHT, game.phase());
    }

    @Test
    void thePhaseEndsWhenTheLastPlayerWhoDidNotVoteDies() {
        skip(V1);
        skip(V2);
        skip(W1);

        List<GameUpdate> updates = game.apply(new KillPlayerEvent(V3)).updates();

        assertEquals(new GameUpdate.PhaseChanged(Phase.NIGHT, 1), updates.getLast());
    }

    @Test
    void skippingADayStillCountsItsVote() {
        game.advancePhase();
        game.advancePhase();
        skip(V1);
        skip(V2);
        skip(V3);

        assertEquals(List.of(new GameUpdate.PhaseSkipVoted(W1, true), new GameUpdate.VoteResult(2, Map.of(), null),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 2)), skip(W1).updates());
    }

    @Test
    void refusesAnUnknownPlayer() {
        assertEquals("unknown player: nobody", skip(PlayerId.of("nobody")).reason());
    }
}
