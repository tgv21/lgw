package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.AbilityGrant;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Speed: number of moves allowed per phase, on the test line map {@code a (10) — b (1) — c (10)}. Every
 * move here waits the cooldown first, so that only the speed limits the moves.
 */
class GameSpeedTest {

    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId W1 = PlayerId.of("w1");

    private MutableClock clock;
    private Game game;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, clock);
    }

    /** Waits the cooldown, then moves. */
    private EventOutcome moveLater(Game target, PlayerId player, String destination) {
        clock.advance(MovementRules.DEFAULT_MOVE_COOLDOWN);
        return target.apply(new MovePlayerEvent(player, destination));
    }

    private EventOutcome moveLater(PlayerId player, String destination) {
        return moveLater(game, player, destination);
    }

    private int speedOf(PlayerId player) {
        return game.player(player).orElseThrow().speed();
    }

    @Test
    void everyPlayerStartsWithTheDefaultSpeedOfTheirRole() {
        assertEquals(2, speedOf(V1));
        assertEquals(2, speedOf(W1));
        assertEquals(Map.of(V1, 2, W1, 2), game.speeds());
        assertEquals(List.of(V1, W1), List.copyOf(game.speeds().keySet()));
        assertEquals(game.speeds(), game.start().speeds());
    }

    @Test
    void aPlayerMovesAsManyTimesPerPhaseAsTheirSpeed() {
        assertTrue(moveLater(V1, "b").accepted());
        assertTrue(moveLater(V1, "c").accepted());

        assertEquals(EventOutcome.rejected("player v1 has no move left this phase (speed: 2)"), moveLater(V1, "b"));
        assertEquals(Optional.of("c"), game.positionOf(V1));
    }

    @Test
    void theMovesStartAgainWithEveryPhase() {
        moveLater(V1, "b");
        moveLater(V1, "c");
        game.advancePhase();

        assertTrue(moveLater(V1, "b").accepted(), "a new night gives new moves");
        assertTrue(moveLater(V1, "a").accepted());
        assertFalse(moveLater(V1, "b").accepted());

        game.advancePhase();
        assertTrue(moveLater(V1, "b").accepted(), "a new day gives new moves");
    }

    @Test
    void theCooldownStillAppliesWhenMovesAreLeft() {
        assertTrue(game.apply(new MovePlayerEvent(V1, "b")).accepted());

        EventOutcome outcome = game.apply(new MovePlayerEvent(V1, "c"));

        assertEquals(EventOutcome.rejected("player v1 can move again in 20000 ms"), outcome);
    }

    @Test
    void theCooldownCarriesOverToTheNextPhase() {
        moveLater(V1, "b");
        game.advancePhase();

        assertFalse(game.apply(new MovePlayerEvent(V1, "c")).accepted());
    }

    @Test
    void aRejectedMoveCostsNoMove() {
        assertFalse(moveLater(V1, "c").accepted(), "c is not adjacent to a");
        assertFalse(moveLater(V1, "castle").accepted());

        assertTrue(moveLater(V1, "b").accepted());
        assertTrue(moveLater(V1, "c").accepted());
    }

    @Test
    void theSpeedIsCheckedBeforeTheCooldown() {
        moveLater(V1, "b");
        moveLater(V1, "c");

        assertEquals(EventOutcome.rejected("player v1 has no move left this phase (speed: 2)"),
                game.apply(new MovePlayerEvent(V1, "b")));
    }

    @Test
    void aPlayerWithoutSpeedNeverMoves() {
        Role statue = new Role("statue", Team.VILLAGER, 0, List.of());
        Game still = TestGames.game(GameId.of("g2"), Map.of(V1, statue, W1, StandardRoles.WEREWOLF), clock);

        assertEquals(EventOutcome.rejected("player v1 has no move left this phase (speed: 0)"),
                moveLater(still, V1, "b"));
    }

    @Test
    void aFastRoleMovesMoreOften() {
        Role hare = new Role("hare", Team.VILLAGER, 4, List.of());
        Game race = TestGames.game(GameId.of("g2"), Map.of(V1, hare, W1, StandardRoles.WEREWOLF), clock);

        assertTrue(moveLater(race, V1, "b").accepted());
        assertTrue(moveLater(race, V1, "c").accepted());
        assertTrue(moveLater(race, V1, "b").accepted());
        assertTrue(moveLater(race, V1, "a").accepted());
        assertFalse(moveLater(race, V1, "b").accepted());
    }

    @Test
    void theWerewolfIsOneFasterDuringTheNight() {
        game.advancePhase();

        assertEquals(3, speedOf(W1));
        assertEquals(2, speedOf(V1), "the villager has no night speed");

        game.advancePhase();

        assertEquals(2, speedOf(W1), "the bonus is taken back at daybreak");
        assertEquals(2, speedOf(V1));
    }

    @Test
    void theNightSpeedNeverAccumulates() {
        for (int night = 0; night < 5; night++) {
            game.advancePhase();
            assertEquals(3, speedOf(W1));
            game.advancePhase();
            assertEquals(2, speedOf(W1));
        }
    }

    @Test
    void theWerewolfMovesThreeTimesPerNight() {
        game.advancePhase();

        assertTrue(moveLater(W1, "b").accepted());
        assertTrue(moveLater(W1, "c").accepted());
        assertTrue(moveLater(W1, "b").accepted());
        assertEquals(EventOutcome.rejected("player w1 has no move left this phase (speed: 3)"), moveLater(W1, "a"));
    }

    @Test
    void theWerewolfMovesTwiceDuringTheDay() {
        assertTrue(moveLater(W1, "b").accepted());
        assertTrue(moveLater(W1, "c").accepted());
        assertFalse(moveLater(W1, "b").accepted());
    }

    @Test
    void anyRoleWithNightSpeedGetsTheBonus() {
        Role owl = new Role("owl", Team.VILLAGER, 1, List.of(AbilityGrant.passive(Ability.NIGHT_SPEED)));
        Game night = TestGames.game(GameId.of("g2"), Map.of(V1, owl, W1, StandardRoles.WEREWOLF), clock);

        night.advancePhase();

        assertEquals(2, night.player(V1).orElseThrow().speed());
        assertEquals(Map.of(V1, 2, W1, 3), night.speeds());
    }

    @Test
    void theBonusIsTakenBackEvenFromADeadWerewolf() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(PlayerId.of("v2"), StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(PlayerId.of("w2"), StandardRoles.WEREWOLF);
        Game larger = TestGames.game(GameId.of("g2"), roles, clock);
        larger.advancePhase();
        larger.apply(new KillPlayerEvent(W1));

        larger.advancePhase();

        assertEquals(2, larger.player(W1).orElseThrow().speed());
    }

    @Test
    void nightSpeedCannotBeUsed() {
        game.advancePhase();

        assertEquals(EventOutcome.rejected("NIGHT_SPEED is passive and cannot be used"),
                game.apply(new UseAbilityEvent(W1, Ability.NIGHT_SPEED, null)));
        assertEquals(List.of(), game.player(W1).orElseThrow().usesOf(Ability.NIGHT_SPEED));
        assertEquals(EventOutcome.rejected("role villager cannot use NIGHT_SPEED"),
                game.apply(new UseAbilityEvent(V1, Ability.NIGHT_SPEED, null)));
    }

    @Test
    void theSpeedDoesNotChangeOnceTheGameIsOver() {
        game.advancePhase();
        game.apply(new KillPlayerEvent(V1));

        assertTrue(game.isOver());
        assertEquals(List.of(), game.advancePhase());
        assertEquals(3, speedOf(W1));
    }
}
