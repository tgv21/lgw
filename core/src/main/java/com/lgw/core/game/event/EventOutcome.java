package com.lgw.core.game.event;

/**
 * Decision of the referee about a submitted event.
 *
 * @param accepted whether the event was applied to the game
 * @param reason   why the event was rejected ({@code null} when accepted)
 */
public record EventOutcome(boolean accepted, String reason) {

    private static final EventOutcome ACCEPTED = new EventOutcome(true, null);

    public static EventOutcome applied() {
        return ACCEPTED;
    }

    public static EventOutcome rejected(String reason) {
        return new EventOutcome(false, reason);
    }
}
