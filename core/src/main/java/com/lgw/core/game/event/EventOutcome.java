package com.lgw.core.game.event;

import java.util.List;
import java.util.Objects;

/**
 * Decision of the referee about a submitted event.
 *
 * @param accepted whether the event was applied to the game
 * @param reason   why the event was rejected ({@code null} when accepted)
 * @param updates  what changed in the game (empty when rejected)
 */
public record EventOutcome(boolean accepted, String reason, List<GameUpdate> updates) {

    public EventOutcome {
        updates = List.copyOf(updates);
    }

    public static EventOutcome applied(GameUpdate... updates) {
        return applied(List.of(updates));
    }

    public static EventOutcome applied(List<GameUpdate> updates) {
        return new EventOutcome(true, null, updates);
    }

    public static EventOutcome rejected(String reason) {
        return new EventOutcome(false, Objects.requireNonNull(reason, "reason"), List.of());
    }
}
