package com.lgw.core.protocol;

/**
 * {@code COUPLE_LEFT}: the lovers of a couple died: a member who was not a lover is back in their own team.
 * For that player only.
 *
 * @param gameId the game
 * @param couple number of the broken couple
 * @param playerId the player released
 * @param team their team from now on
 */
public record CoupleLeftMessage(String gameId, int couple, String playerId, String team) implements OutgoingMessage {
}
