package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestMaps;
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
        game = newGame(assignments);
    }

    /** Every player starts on {@code a} of the test line map. */
    private static Game newGame(Map<PlayerId, Team> assignments) {
        Map<PlayerId, String> positions = new LinkedHashMap<>();
        assignments.keySet().forEach(player -> positions.put(player, "a"));
        return new Game(GAME_ID, assignments, TestMaps.line(), positions, new MutableClock());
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
    void describesItsStart() {
        GameStart start = game.start();

        assertEquals(GAME_ID, start.gameId());
        assertEquals(TestMaps.LINE, start.mapName());
        assertEquals(game.assignments(), start.assignments());
        assertEquals(List.of(V1, W1, V2, V3, W2), List.copyOf(start.positions().keySet()));
        assertTrue(start.positions().values().stream().allMatch("a"::equals));
        assertEquals(TestMaps.LINE, game.map().name());
    }

    @Test
    void exposesAssignmentsInConfigurationOrder() {
        assertEquals(List.of(V1, W1, V2, V3, W2), List.copyOf(game.assignments().keySet()));
        assertEquals(Team.WEREWOLF, game.assignments().get(W1));
    }

    @Test
    void killsAPlayer() {
        EventOutcome outcome = game.apply(kill(V1));

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerKilled(V1)), outcome);
        assertFalse(game.player(V1).orElseThrow().isAlive());
        assertFalse(game.isOver());
    }

    @Test
    void aDeadPlayerLeavesTheMap() {
        assertEquals(Optional.of("a"), game.positionOf(V1));
        assertEquals(5, game.occupancy("a"));

        game.apply(kill(V1));

        assertEquals(Optional.empty(), game.positionOf(V1));
        assertEquals(4, game.occupancy("a"));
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
        Game single = newGame(Map.of(V1, Team.VILLAGER, V2, Team.VILLAGER));

        assertTrue(single.isOver());
        assertEquals(Team.VILLAGER, single.result().orElseThrow().winningTeam());
    }

    @Test
    void unknownPlayerLookupIsEmpty() {
        assertEquals(Optional.empty(), game.player(PlayerId.of("ghost")));
    }

    @Test
    void validatesItsArguments() {
        MapDefinition map = TestMaps.line();
        MutableClock clock = new MutableClock();
        Map<PlayerId, Team> teams = Map.of(V1, Team.VILLAGER, W1, Team.WEREWOLF);
        Map<PlayerId, String> positions = Map.of(V1, "a", W1, "a");
        assertThrows(NullPointerException.class, () -> new Game(null, teams, map, positions, clock));
        assertThrows(NullPointerException.class, () -> new Game(GAME_ID, null, map, positions, clock));
        assertThrows(NullPointerException.class, () -> new Game(GAME_ID, teams, null, positions, clock));
        assertThrows(NullPointerException.class, () -> new Game(GAME_ID, teams, map, null, clock));
        assertThrows(NullPointerException.class, () -> new Game(GAME_ID, teams, map, positions, null));
        assertThrows(IllegalArgumentException.class, () -> new Game(GAME_ID, Map.of(), map, Map.of(), clock));
        assertThrows(IllegalArgumentException.class,
                () -> new Game(GAME_ID, teams, map, Map.of(V1, "a"), clock), "a player without place");
        assertThrows(IllegalArgumentException.class,
                () -> new Game(GAME_ID, teams, map, Map.of(V1, "a", W1, "nowhere"), clock), "unknown place");
        assertThrows(IllegalArgumentException.class,
                () -> new Game(GAME_ID, teams, map, Map.of(V1, "b", W1, "b"), clock), "over capacity");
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
