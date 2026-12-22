package com.lgw.core.protocol;

/**
 * {@code ROLE_SEEN}: a seer learned the role of a player. For the seer only.
 *
 * @param gameId   the game
 * @param playerId the seer
 * @param target   the seen player
 * @param role     role name of the seen player
 */
public record RoleSeenMessage(String gameId, String playerId, String target, String role) implements OutgoingMessage {
}
