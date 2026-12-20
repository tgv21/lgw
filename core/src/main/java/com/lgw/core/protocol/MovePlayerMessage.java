package com.lgw.core.protocol;

/**
 * {@code MOVE_PLAYER}: event of a player deciding to move to an adjacent place.
 *
 * @param gameId      the game
 * @param playerId    the moving player
 * @param destination name of the place to go to
 */
public record MovePlayerMessage(String gameId, String playerId, String destination) implements IncomingMessage {
}
