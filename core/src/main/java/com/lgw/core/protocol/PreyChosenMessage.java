package com.lgw.core.protocol;

/**
 * {@code PREY_CHOSEN}: the white werewolf chose the player who dies at dawn. For the white werewolf only.
 *
 * @param gameId the game
 * @param playerId the white werewolf
 * @param target the player who dies at dawn
 */
public record PreyChosenMessage(String gameId, String playerId, String target) implements OutgoingMessage {
}
