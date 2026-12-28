package com.lgw.core.protocol;

/**
 * {@code EVENT_REJECTED}: the referee refused an event; the game state is unchanged.
 *
 * @param gameId    the game (may be {@code null} if it was missing)
 * @param eventType type of the refused event, e.g. {@code KILL_PLAYER}
 * @param reason    why the event was refused
 */
public record EventRejectedMessage(String gameId, String eventType, String reason) implements OutgoingMessage {
}
