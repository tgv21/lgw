package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Movement rules, on the test line map {@code a (10) — b (1) — c (10)}.
 */
class GameMovementTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private MutableClock clock;
    private Game game;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, clock);
    }

    private EventOutcome move(PlayerId player, String destination) {
        return game.apply(new MovePlayerEvent(player, destination));
    }

    @Test
    void movesToAnAdjacentPlace() {
        EventOutcome outcome = move(V1, "b");

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerMoved(V1, "a", "b")), outcome);
        assertEquals(Optional.of("b"), game.positionOf(V1));
        assertEquals(1, game.occupancy("b"));
        assertEquals(3, game.occupancy("a"));
    }

    @Test
    void theFirstMoveNeedsNoWait() {
        clock.advance(Duration.ZERO);

        assertTrue(move(V1, "b").accepted());
    }

    @Test
    void refusesANonAdjacentPlace() {
        assertEquals(EventOutcome.rejected("place c is not adjacent to a"), move(V1, "c"));
        assertEquals(Optional.of("a"), game.positionOf(V1));
    }

    @Test
    void refusesToStayInPlace() {
        assertEquals(EventOutcome.rejected("place a is not adjacent to a"), move(V1, "a"));
    }

    @Test
    void refusesAnUnknownPlace() {
        assertEquals(EventOutcome.rejected("unknown place: castle"), move(V1, "castle"));
    }

    @Test
    void refusesAFullPlace() {
        move(V1, "b");

        assertEquals(EventOutcome.rejected("place b is full"), move(V2, "b"));
        assertEquals(Optional.of("a"), game.positionOf(V2));
    }

    @Test
    void aPlaceIsFreedWhenItsOccupantLeaves() {
        move(V1, "b");
        clock.advance(MovementRules.DEFAULT_MOVE_COOLDOWN);
        move(V1, "c");

        assertTrue(move(V2, "b").accepted());
    }

    @Test
    void aPlaceIsFreedWhenItsOccupantDies() {
        move(V1, "b");
        game.apply(new KillPlayerEvent(V1));

        assertTrue(move(V2, "b").accepted());
    }

    @Test
    void refusesAnUnknownPlayer() {
        assertEquals(EventOutcome.rejected("unknown player: ghost"), move(PlayerId.of("ghost"), "b"));
    }

    @Test
    void refusesADeadPlayer() {
        game.apply(new KillPlayerEvent(V1));

        assertEquals(EventOutcome.rejected("player v1 is dead"), move(V1, "b"));
    }

    @Test
    void waitsTheCooldownBetweenTwoMoves() {
        move(V1, "b");
        clock.advance(Duration.ofSeconds(2));

        assertEquals(EventOutcome.rejected("player v1 can move again in 18000 ms"), move(V1, "c"));

        clock.advance(Duration.ofMillis(17999));
        assertEquals(EventOutcome.rejected("player v1 can move again in 1 ms"), move(V1, "c"));

        clock.advance(Duration.ofMillis(1));
        assertTrue(move(V1, "c").accepted());
    }

    @Test
    void theDefaultCooldownIsTwentySeconds() {
        assertEquals(Duration.ofSeconds(20), MovementRules.DEFAULT_MOVE_COOLDOWN);
        assertEquals(Duration.ofSeconds(20), game.moveCooldown());
    }

    @Test
    void theDefaultCooldownNeverExceedsThePhase() {
        assertEquals(Duration.ofSeconds(20), MovementRules.defaultCooldown(Duration.ofSeconds(60)));
        assertEquals(Duration.ofSeconds(20), MovementRules.defaultCooldown(Duration.ofSeconds(20)));
        assertEquals(Duration.ofSeconds(5), MovementRules.defaultCooldown(Duration.ofSeconds(5)));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 7, 45, 60})
    void waitsTheCooldownChosenForTheGame(int seconds) {
        game = TestGames.game(GameId.of("g1"), Map.of(V1, StandardRoles.VILLAGER, W1, StandardRoles.WEREWOLF),
                Map.of(V1, "a", W1, "a"), clock, Duration.ofSeconds(seconds));
        assertEquals(Duration.ofSeconds(seconds), game.start().moveCooldown());
        assertTrue(move(V1, "b").accepted());

        assertEquals(EventOutcome.rejected("player v1 can move again in " + seconds * 1000 + " ms"), move(V1, "c"));
        clock.advance(Duration.ofSeconds(seconds).minusMillis(1));
        assertEquals(EventOutcome.rejected("player v1 can move again in 1 ms"), move(V1, "c"));
        clock.advance(Duration.ofMillis(1));
        assertTrue(move(V1, "c").accepted());
    }

    @Test
    void theCooldownIsPerPlayer() {
        move(V1, "b");

        clock.advance(MovementRules.DEFAULT_MOVE_COOLDOWN);
        move(V1, "c");

        assertTrue(move(W1, "b").accepted(), "W1 never moved: no cooldown");
    }

    @Test
    void aRejectedMoveDoesNotStartTheCooldown() {
        assertFalse(move(V2, "c").accepted());

        assertTrue(move(V2, "b").accepted());
    }

    @Test
    void refusesMovesOnceTheGameIsOver() {
        game.apply(new KillPlayerEvent(W1));
        game.apply(new KillPlayerEvent(W2));

        assertEquals(EventOutcome.rejected("game is over"), move(V1, "b"));
    }
}
