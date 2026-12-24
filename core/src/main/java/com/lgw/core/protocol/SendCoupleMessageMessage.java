package com.lgw.core.protocol;

/**
 * {@code SEND_COUPLE_MESSAGE}: a lover writes to the other lover of their couple.
 *
 * @param gameId   the game
 * @param playerId the lover writing
 * @param text     the message (not blank, at most 500 characters)
 */
public record SendCoupleMessageMessage(String gameId, String playerId, String text) implements IncomingMessage {
}
