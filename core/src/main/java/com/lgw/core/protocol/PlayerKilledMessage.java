package com.lgw.core.protocol;

/**
 * {@code PLAYER_KILLED}: a player died (administration kill or ability of another player).
 *
 * @param gameId   the game
 * @param playerId the dead player
 * @param killerId the player whose ability killed them, {@code null} for an administration kill
 */
public record PlayerKilledMessage(String gameId, String playerId, String killerId) implements OutgoingMessage {
}
