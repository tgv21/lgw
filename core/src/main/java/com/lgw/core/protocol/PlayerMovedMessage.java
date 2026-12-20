package com.lgw.core.protocol;

/**
 * {@code PLAYER_MOVED}: the referee accepted a move.
 *
 * @param gameId   the game
 * @param playerId the player who moved
 * @param from     the place they left
 * @param to       the place they are now on
 */
public record PlayerMovedMessage(String gameId, String playerId, String from, String to) implements OutgoingMessage {
}
