package com.lgw.core.protocol;

import java.util.List;

/**
 * {@code COUPLE_JOINED}: a player who is not a lover joined a couple (the cupid who formed it). For that
 * player only.
 *
 * @param gameId the game
 * @param couple number of the couple
 * @param playerId the player who joined
 * @param lovers the two lovers
 */
public record CoupleJoinedMessage(String gameId, int couple, String playerId, List<String> lovers)
        implements OutgoingMessage {

    public CoupleJoinedMessage {
        lovers = List.copyOf(lovers);
    }
}
