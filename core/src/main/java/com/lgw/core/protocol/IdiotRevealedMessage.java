package com.lgw.core.protocol;

/**
 * {@code IDIOT_REVEALED}: the village voted out the village idiot, who survives but loses the vote.
 * For the whole village.
 *
 * @param gameId   the game
 * @param playerId the village idiot
 */
public record IdiotRevealedMessage(String gameId, String playerId) implements OutgoingMessage {
}
