package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.UseAbilityEvent;
import com.lgw.core.role.Ability;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventOutcomeTest {

    @Test
    void appliedHasNoReason() {
        assertTrue(EventOutcome.applied().accepted());
        assertNull(EventOutcome.applied().reason());
        assertEquals(List.of(), EventOutcome.applied().updates());
    }

    @Test
    void appliedKeepsItsUpdatesInOrder() {
        GameUpdate moved = new GameUpdate.PlayerMoved(PlayerId.of("p1"), "a", "b");
        GameUpdate killed = new GameUpdate.PlayerKilled(PlayerId.of("p1"), null, DeathCause.ADMIN);

        assertEquals(List.of(moved, killed), EventOutcome.applied(moved, killed).updates());
    }

    @Test
    void rejectedHasNoUpdatesAndRequiresAReason() {
        assertEquals(List.of(), EventOutcome.rejected("nope").updates());
        assertThrows(NullPointerException.class, () -> EventOutcome.rejected(null));
    }

    @Test
    void abilityEventRequiresAUserAndAnAbilityButNotATarget() {
        assertThrows(NullPointerException.class, () -> new UseAbilityEvent(null, Ability.NIGHT_KILL, null));
        assertThrows(NullPointerException.class, () -> new UseAbilityEvent(PlayerId.of("p1"), null, null));
        assertEquals(null, new UseAbilityEvent(PlayerId.of("p1"), Ability.NIGHT_KILL, null).target());
    }

    @Test
    void moveEventRequiresAPlayerAndADestination() {
        assertThrows(NullPointerException.class, () -> new MovePlayerEvent(null, "a"));
        assertThrows(NullPointerException.class, () -> new MovePlayerEvent(PlayerId.of("p1"), null));
        assertEquals("a", new MovePlayerEvent(PlayerId.of("p1"), "a").destination());
    }

    @Test
    void rejectedKeepsItsReason() {
        EventOutcome outcome = EventOutcome.rejected("nope");

        assertFalse(outcome.accepted());
        assertEquals("nope", outcome.reason());
    }

    @Test
    void killEventRequiresATarget() {
        assertThrows(NullPointerException.class, () -> new KillPlayerEvent(null));
        assertEquals(PlayerId.of("p1"), new KillPlayerEvent(PlayerId.of("p1")).target());
    }
}
