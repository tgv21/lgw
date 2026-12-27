package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GamePhaseTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId W1 = PlayerId.of("w1");

    private Game game;

    @BeforeEach
    void setUp() {
        game = TestGames.game(GameId.of("g1"), Map.of(V1, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF),
                new MutableClock());
    }

    @Test
    void startsOnTheFirstDay() {
        assertEquals(Phase.DAY, game.phase());
        assertEquals(1, game.day());
        assertEquals(TestGames.PHASE, game.phaseDuration());
    }

    @Test
    void alternatesDayAndNight() {
        assertEquals(List.of(new GameUpdate.MayorElected(Map.of(), null),
                new GameUpdate.PhaseChanged(Phase.NIGHT, 1)), game.advancePhase(), "nobody dies on the first day");
        assertEquals(Phase.NIGHT, game.phase());
        assertEquals(1, game.day(), "the night belongs to the day before it");

        assertEquals(List.of(new GameUpdate.PhaseChanged(Phase.DAY, 2)), game.advancePhase());
        assertEquals(Phase.DAY, game.phase());
        assertEquals(2, game.day());

        assertEquals(List.of(new GameUpdate.VoteResult(2, Map.of(), null), new GameUpdate.PhaseChanged(Phase.NIGHT, 2)),
                game.advancePhase());
    }

    @Test
    void noLongerChangesOnceOver() {
        game.apply(new KillPlayerEvent(W1));

        assertEquals(List.of(), game.advancePhase());
        assertEquals(Phase.DAY, game.phase());
    }

    @Test
    void phaseNextAlternates() {
        assertEquals(Phase.NIGHT, Phase.DAY.next());
        assertEquals(Phase.DAY, Phase.NIGHT.next());
    }
}
