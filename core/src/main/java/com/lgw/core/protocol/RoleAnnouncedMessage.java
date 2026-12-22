package com.lgw.core.protocol;

/**
 * {@code ROLE_ANNOUNCED}: a chatty seer saw a role. For every player; deliberately without the seen
 * player nor the seer.
 *
 * @param gameId the game
 * @param role   the seen role name
 */
public record RoleAnnouncedMessage(String gameId, String role) implements OutgoingMessage {
}
