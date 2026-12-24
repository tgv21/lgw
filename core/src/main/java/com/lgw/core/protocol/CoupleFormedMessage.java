package com.lgw.core.protocol;

/**
 * {@code COUPLE_FORMED}: a player became one of the two lovers of a new couple. For that lover only.
 *
 * @param gameId the game
 * @param couple number of the couple in the game (from 1)
 * @param playerId the lover
 * @param partnerId the other lover
 */
public record CoupleFormedMessage(String gameId, int couple, String playerId, String partnerId)
        implements OutgoingMessage {
}
