package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.KillPlayerEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameTest {

    private static final GameId GAME_ID = GameId.of("g1");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private Game game;

    @BeforeEach
    void setUp() {
        Map<PlayerId, Team> assignments = new LinkedHashMap<>();
        assignments.put(V1, Team.VILLAGER);
        assignments.put(W1, Team.WEREWOLF);
        assignments.put(V2, Team.VILLAGER);
        assignments.put(V3, Team.VILLAGER);
        assignments.put(W2, Team.WEREWOLF);
        game = new Game(GAME_ID, assignments);
    }

    private static KillPlayerEvent kill(PlayerId target) {
        return new KillPlayerEvent(target);
    }

    @Test
    void startsRunningWithEveryPlayerAlive() {
        assertEquals(GAME_ID, game.id());
        assertFalse(game.isOver());
        assertEquals(Optional.empty(), game.result());
        assertTrue(game.player(V1).orElseThrow().isAlive());
        assertTrue(game.player(W2).orElseThrow().isAlive());
    }

    @Test
    void exposesAssignmentsInConfigurationOrder() {
        assertEquals(List.of(V1, W1, V2, V3, W2), List.copyOf(game.assignments().keySet()));
        assertEquals(Team.WEREWOLF, game.assignments().get(W1));
    }

    @Test
    void killsAPlayer() {
        EventOutcome outcome = game.apply(kill(V1));

        assertEquals(EventOutcome.applied(), outcome);
        assertFalse(game.player(V1).orElseThrow().isAlive());
        assertFalse(game.isOver());
    }

    @Test
    void rejectsKillingAnUnknownPlayer() {
        EventOutcome outcome = game.apply(kill(PlayerId.of("ghost")));

        assertEquals(EventOutcome.rejected("unknown player: ghost"), outcome);
        assertFalse(game.isOver());
    }

    @Test
    void rejectsKillingADeadPlayer() {
        game.apply(kill(V1));

        EventOutcome outcome = game.apply(kill(V1));

        assertEquals(EventOutcome.rejected("player v1 is already dead"), outcome);
    }

    @Test
    void villagersWinWhenTheLastWerewolfDies() {
        game.apply(kill(V1));
        game.apply(kill(W1));
        assertFalse(game.isOver());

        game.apply(kill(W2));

        assertTrue(game.isOver());
        GameResult result = game.result().orElseThrow();
        assertEquals(GAME_ID, result.gameId());
        assertEquals(Team.VILLAGER, result.winningTeam());
        // Dead villagers win too.
        assertEquals(List.of(V1, V2, V3), result.winners());
    }

    @Test
    void werewolvesWinWhenTheLastVillagerDies() {
        game.apply(kill(V1));
        game.apply(kill(V2));
        game.apply(kill(W2));
        assertFalse(game.isOver());

        game.apply(kill(V3));

        assertTrue(game.isOver());
        GameResult result = game.result().orElseThrow();
        assertEquals(Team.WEREWOLF, result.winningTeam());
        assertEquals(List.of(W1, W2), result.winners());
    }

    @Test
    void rejectsEveryEventOnceOver() {
        game.apply(kill(W1));
        game.apply(kill(W2));

        assertEquals(EventOutcome.rejected("game is over"), game.apply(kill(V1)));
        assertTrue(game.player(V1).orElseThrow().isAlive());
    }

    @Test
    void aSingleTeamGameIsOverFromTheStart() {
        Game single = new Game(GAME_ID, Map.of(V1, Team.VILLAGER, V2, Team.VILLAGER));

        assertTrue(single.isOver());
        assertEquals(Team.VILLAGER, single.result().orElseThrow().winningTeam());
    }

    @Test
    void unknownPlayerLookupIsEmpty() {
        assertEquals(Optional.empty(), game.player(PlayerId.of("ghost")));
    }

    @Test
    void validatesItsArguments() {
        assertThrows(NullPointerException.class, () -> new Game(null, Map.of(V1, Team.VILLAGER)));
        assertThrows(NullPointerException.class, () -> new Game(GAME_ID, null));
        assertThrows(IllegalArgumentException.class, () -> new Game(GAME_ID, Map.of()));
        assertThrows(NullPointerException.class, () -> game.apply(null));
    }

    @Test
    void resultWinnersAreImmutable() {
        game.apply(kill(W1));
        game.apply(kill(W2));

        assertThrows(UnsupportedOperationException.class,
                () -> game.result().orElseThrow().winners().add(PlayerId.of("x")));
    }
}
