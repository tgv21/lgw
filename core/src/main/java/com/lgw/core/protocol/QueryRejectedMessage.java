package com.lgw.core.protocol;

/**
 * {@code QUERY_REJECTED}: a query about a game could not be answered (e.g. unknown game).
 *
 * @param gameId the game
 * @param query  type of the query (e.g. {@code GET_MARKS})
 * @param reason why
 */
public record QueryRejectedMessage(String gameId, String query, String reason) implements OutgoingMessage {
}
