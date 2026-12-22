package com.lgw.core.protocol;

/**
 * {@code PLAYER_KILLED}: a player died (administration kill, ability of another player, or vote).
 *
 * @param gameId   the game
 * @param playerId the dead player
 * @param killerId the player whose ability killed them, {@code null} when no single player killed them (administration kill, werewolves, vote); the
 *                 assassin for {@code ASSASSIN}
 * @param cause    why the player died: {@code ADMIN}, {@code WEREWOLVES}, {@code VOTE} or {@code ASSASSIN}
 */
public record PlayerKilledMessage(String gameId, String playerId, String killerId, String cause)
        implements OutgoingMessage {
}
