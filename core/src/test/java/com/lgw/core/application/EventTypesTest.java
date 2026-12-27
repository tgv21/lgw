package com.lgw.core.application;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.event.KillPlayerEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventTypesTest {

    @Test
    void namesTheKillEvent() {
        assertEquals("KILL_PLAYER", EventTypes.of(new KillPlayerEvent(PlayerId.of("p1"))));
    }

    @Test
    void namesTheMoveEvent() {
        assertEquals("MOVE_PLAYER", EventTypes.of(new com.lgw.core.game.event.MovePlayerEvent(PlayerId.of("p1"), "a")));
    }

    @Test
    void namesTheAbilityEvent() {
        assertEquals("USE_ABILITY", EventTypes.of(new com.lgw.core.game.event.UseAbilityEvent(PlayerId.of("p1"),
                com.lgw.core.role.Ability.MARK, PlayerId.of("p2"))));
    }

    @Test
    void namesTheCoupleMessageEvent() {
        assertEquals("SEND_COUPLE_MESSAGE", EventTypes.of(new com.lgw.core.game.event.SendCoupleMessageEvent(
                PlayerId.of("p1"), "hi")));
    }

    @Test
    void namesTheSkipEvent() {
        assertEquals("SKIP_PHASE", EventTypes.of(new com.lgw.core.game.event.SkipPhaseEvent(PlayerId.of("p1"), true)));
    }
}
