package com.lgw.core.protocol;

/**
 * {@code PLAYER_PROTECTED}: a bodyguard protects a player from the werewolves of the following night.
 * For the bodyguard only.
 *
 * @param gameId   the game
 * @param playerId the bodyguard
 * @param target   the protected player
 */
public record PlayerProtectedMessage(String gameId, String playerId, String target) implements OutgoingMessage {
}
