package com.lgw.core.protocol;

/**
 * {@code COUPLE_MESSAGE}: a message on the chat of a couple. For both lovers.
 *
 * @param gameId the game
 * @param couple number of the couple
 * @param playerId the lover who wrote it
 * @param recipientId the other lover
 * @param text the message
 */
public record CoupleChatMessage(String gameId, int couple, String playerId, String recipientId, String text)
        implements OutgoingMessage {
}
