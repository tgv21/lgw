package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.KillPlayerEvent;
import org.junit.jupiter.api.Test;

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
