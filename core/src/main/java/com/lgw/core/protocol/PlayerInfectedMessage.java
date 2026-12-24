package com.lgw.core.protocol;

/**
 * {@code PLAYER_INFECTED}: the victim of the werewolves was infected instead of killed: they joined the
 * werewolves. For that player only.
 *
 * @param gameId the game
 * @param playerId the infected player
 */
public record PlayerInfectedMessage(String gameId, String playerId) implements OutgoingMessage {
}
