package com.lgw.core.protocol;

/**
 * {@code PLAYER_KILLED}: the referee accepted a kill event; the player is dead.
 *
 * @param gameId   the game
 * @param playerId the dead player
 */
public record PlayerKilledMessage(String gameId, String playerId) implements OutgoingMessage {
}
