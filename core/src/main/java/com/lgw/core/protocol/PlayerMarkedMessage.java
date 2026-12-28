package com.lgw.core.protocol;

/**
 * {@code PLAYER_MARKED}: a werewolf marked a player for the night.
 *
 * @param gameId   the game
 * @param playerId the werewolf
 * @param target   the marked player
 */
public record PlayerMarkedMessage(String gameId, String playerId, String target) implements OutgoingMessage {
}
