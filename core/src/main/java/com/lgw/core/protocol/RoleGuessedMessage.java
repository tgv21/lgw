package com.lgw.core.protocol;

/**
 * {@code ROLE_GUESSED}: Kira made a guess for the night; whether it is right is only known at dawn. For Kira only.
 *
 * @param gameId the game
 * @param playerId Kira
 * @param target the player whose role was guessed
 * @param role the guessed role name
 */
public record RoleGuessedMessage(String gameId, String playerId, String target, String role)
        implements OutgoingMessage {
}
