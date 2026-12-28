package com.lgw.core.protocol;

/**
 * {@code VOTE_CAST}: a vote was accepted. It does not say against whom: votes stay secret until
 * {@code VOTE_RESULT} at the end of the day.
 *
 * @param gameId   the game
 * @param playerId the player who voted
 */
public record VoteCastMessage(String gameId, String playerId) implements OutgoingMessage {
}
