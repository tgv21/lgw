package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.StandardRoles;
import com.lgw.core.testsupport.MutableClock;
import com.lgw.core.testsupport.TestGames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The assassin: a fast solo player who kills at night, never two nights in a row, without corpse.
 */
class GameAssassinTest {

    private static final PlayerId ASSASSIN = PlayerId.of("assassin");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId V3 = PlayerId.of("v3");
    private static final PlayerId GUARD = PlayerId.of("guard");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private final MutableClock clock = new MutableClock();
    private Game game;

    /** Everyone on {@code a}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(ASSASSIN, StandardRoles.ASSASSIN);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(V3, StandardRoles.VILLAGER);
        roles.put(GUARD, StandardRoles.BODYGUARD);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, clock);
    }

    private EventOutcome assassinate(PlayerId target) {
        return game.apply(new UseAbilityEvent(ASSASSIN, Ability.ASSASSINATE, target));
    }

    /** Ends the current phase and the next one: back to the same phase of the next day. */
    private void nextDay() {
        game.advancePhase();
        game.advancePhase();
    }

    @Test
    void startsAloneWithASpeedOfThree() {
        assertEquals(Team.SOLO, game.teams().get(ASSASSIN));
        assertEquals(3, game.speeds().get(ASSASSIN));
    }

    @Test
    void killsAtOnceDuringTheNightWithoutCorpse() {
        game.advancePhase();

        assertEquals(EventOutcome.applied(new GameUpdate.PlayerKilled(V1, ASSASSIN, DeathCause.ASSASSIN)),
                assassinate(V1));
        assertFalse(game.player(V1).orElseThrow().isAlive());
        assertEquals(java.util.Optional.empty(), game.positionOf(V1));
        assertEquals(List.of(), game.corpses());
    }

    @Test
    void onlyAPlayerOnTheSamePlace() {
        game.apply(new MovePlayerEvent(V1, "b"));
        game.advancePhase();

        assertEquals(EventOutcome.rejected("player v1 is not on the same place"), assassinate(V1));
        assertTrue(assassinate(V2).accepted(), "a refused kill costs nothing");
    }

    @Test
    void onceANight() {
        game.advancePhase();
        assassinate(V1);

        assertEquals(EventOutcome.rejected("ASSASSINATE already used (limit: 1 per phase, not two days in a row)"),
                assassinate(V2));
    }

    @Test
    void neverTwoNightsInARow() {
        game.advancePhase();
        assassinate(V1);
        nextDay();

        assertEquals(EventOutcome.rejected("ASSASSINATE already used (limit: 1 per phase, not two days in a row)"),
                assassinate(V2));

        nextDay();
        assertTrue(assassinate(V2).accepted(), "again after a night without killing");
    }

    @Test
    void aNightWithoutKillingAllowsTheNextOne() {
        game.advancePhase();
        nextDay();

        assertTrue(assassinate(V1).accepted());
    }

    @Test
    void onlyDuringTheNight() {
        assertEquals(EventOutcome.rejected("ASSASSINATE can only be used during the night"),
                assassinate(V1));
    }

    @Test
    void theBodyguardDoesNotProtectFromTheAssassin() {
        game.apply(new UseAbilityEvent(GUARD, Ability.PROTECT, V1));
        game.advancePhase();

        assertTrue(assassinate(V1).accepted());
        assertFalse(game.player(V1).orElseThrow().isAlive());
    }

    @Test
    void theMarksOnTheVictimAreDropped() {
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.MARK, V1));
        game.apply(new UseAbilityEvent(W2, Ability.MARK, V1));
        game.apply(new UseAbilityEvent(W1, Ability.MARK, V2));

        assassinate(V1);

        assertEquals(Map.of(V2, List.of(W1)), game.marks());
        assertTrue(game.advancePhase().contains(new GameUpdate.PlayerKilled(V2, null, DeathCause.WEREWOLVES)));
    }

    @Test
    void theWerewolvesMayKillTheAssassin() {
        game.advancePhase();
        game.apply(new UseAbilityEvent(W1, Ability.MARK, ASSASSIN));

        game.advancePhase();

        assertFalse(game.player(ASSASSIN).orElseThrow().isAlive());
    }

    @Test
    void winsAloneByKillingTheLastOtherPlayer() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(ASSASSIN, StandardRoles.ASSASSIN);
        roles.put(V1, StandardRoles.VILLAGER);
        game = TestGames.game(GameId.of("g2"), roles, clock);
        game.advancePhase();

        assassinate(V1);

        assertEquals(new GameResult(GameId.of("g2"), Team.SOLO, List.of(ASSASSIN)), game.result().orElseThrow());
    }

    @Test
    void movesThreeTimesAPhase() {
        for (String place : List.of("b", "a", "b")) {
            assertTrue(game.apply(new MovePlayerEvent(ASSASSIN, place)).accepted(), place);
            clock.advance(Duration.ofSeconds(20));
        }

        assertFalse(game.apply(new MovePlayerEvent(ASSASSIN, "c")).accepted());
        assertEquals(Phase.DAY, game.phase());
    }
}
