package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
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

/**
 * {@link Ability#PROTECT} of the bodyguard against the werewolves of the following night.
 */
class GameBodyguardTest {

    private static final PlayerId GUARD = PlayerId.of("guard");
    private static final PlayerId V1 = PlayerId.of("v1");
    private static final PlayerId V2 = PlayerId.of("v2");
    private static final PlayerId W1 = PlayerId.of("w1");
    private static final PlayerId W2 = PlayerId.of("w2");

    private Game game;

    /** Everyone on {@code a}. */
    @BeforeEach
    void setUp() {
        Map<PlayerId, Role> roles = new LinkedHashMap<>();
        roles.put(GUARD, StandardRoles.BODYGUARD);
        roles.put(V1, StandardRoles.VILLAGER);
        roles.put(V2, StandardRoles.VILLAGER);
        roles.put(W1, StandardRoles.WEREWOLF);
        roles.put(W2, StandardRoles.WEREWOLF);
        game = TestGames.game(GameId.of("g1"), roles, new MutableClock());
    }

    private EventOutcome protect(PlayerId target) {
        return game.apply(new UseAbilityEvent(GUARD, Ability.PROTECT, target));
    }

    private void mark(PlayerId werewolf, PlayerId target) {
        assertTrue(game.apply(new UseAbilityEvent(werewolf, Ability.MARK, target)).accepted());
    }

    @Test
    void aProtectedPlayerSurvivesTheWerewolves() {
        assertEquals(EventOutcome.applied(new GameUpdate.PlayerProtected(GUARD, V1)), protect(V1));
        game.advancePhase();
        mark(W1, V1);
        mark(W2, V1);

        assertEquals(List.of(new GameUpdate.PhaseChanged(Phase.DAY, 2)), game.advancePhase());
        assertTrue(game.player(V1).orElseThrow().isAlive());
        assertEquals(Map.of(), game.marks(), "the marks are cleared anyway");
    }

    @Test
    void anUnprotectedVictimStillDies() {
        protect(V2);
        game.advancePhase();
        mark(W1, V1);

        assertEquals(new GameUpdate.PlayerKilled(V1, null, DeathCause.WEREWOLVES), game.advancePhase().getFirst());
    }

    @Test
    void theBodyguardMayProtectThemselves() {
        assertTrue(protect(GUARD).accepted());
        game.advancePhase();
        mark(W1, GUARD);

        game.advancePhase();

        assertTrue(game.player(GUARD).orElseThrow().isAlive());
    }

    @Test
    void theProtectionOnlyLastsOneNight() {
        protect(V1);
        game.advancePhase();
        game.advancePhase();
        game.advancePhase();
        mark(W1, V1);

        game.advancePhase();

        assertFalse(game.player(V1).orElseThrow().isAlive());
    }

    @Test
    void theProtectionIsLostIfTheBodyguardDies() {
        protect(V1);
        game.apply(new KillPlayerEvent(GUARD));
        game.advancePhase();
        mark(W1, V1);

        game.advancePhase();

        assertFalse(game.player(V1).orElseThrow().isAlive());
    }

    @Test
    void aProtectionDoesNotRedrawTheVictimOnATie() {
        protect(V1);
        game.advancePhase();
        mark(W1, V1);
        mark(W2, V2);

        List<GameUpdate> updates = game.advancePhase();

        boolean v2Died = updates.contains(new GameUpdate.PlayerKilled(V2, null, DeathCause.WEREWOLVES));
        assertEquals(v2Died, !game.player(V2).orElseThrow().isAlive());
        assertTrue(game.player(V1).orElseThrow().isAlive());
    }

    @Test
    void notTheSamePlayerTwoDaysInARow() {
        protect(V1);
        game.advancePhase();
        game.advancePhase();

        assertEquals(EventOutcome.rejected("player v1 cannot be protected two days in a row"), protect(V1));
        assertEquals(EventOutcome.applied(new GameUpdate.PlayerProtected(GUARD, V2)), protect(V2),
                "a refused protection costs nothing");

        game.advancePhase();
        game.advancePhase();
        assertTrue(protect(V1).accepted(), "V1 was not protected the day before");
    }

    @Test
    void theSamePlayerAgainAfterADayWithoutProtection() {
        protect(V1);
        game.advancePhase();
        game.advancePhase();
        game.advancePhase();
        game.advancePhase();

        assertTrue(protect(V1).accepted());
    }

    @Test
    void theBodyguardCannotProtectThemselvesTwoDaysInARow() {
        protect(GUARD);
        game.advancePhase();
        game.advancePhase();

        assertEquals(EventOutcome.rejected("player guard cannot be protected two days in a row"), protect(GUARD));
    }

    @Test
    void oncePerDayAndOnlyDuringTheDay() {
        protect(V1);
        assertEquals(EventOutcome.rejected("PROTECT already used (limit: 1 per phase)"), protect(V2));

        game.advancePhase();
        assertEquals(EventOutcome.rejected("PROTECT can only be used during the day"), protect(V2));
    }

    @Test
    void needsALivingTarget() {
        assertEquals(EventOutcome.rejected("PROTECT needs a target"), protect(null));
        assertEquals(EventOutcome.rejected("unknown player: ghost"), protect(PlayerId.of("ghost")));
        game.apply(new KillPlayerEvent(V2));
        assertEquals(EventOutcome.rejected("player v2 is already dead"), protect(V2));
    }

    @Test
    void doesNotProtectFromTheVillage() {
        game.advancePhase();
        game.advancePhase();
        protect(V1);
        game.apply(new UseAbilityEvent(W1, Ability.VOTE, V1));

        game.advancePhase();

        assertFalse(game.player(V1).orElseThrow().isAlive());
    }
}
