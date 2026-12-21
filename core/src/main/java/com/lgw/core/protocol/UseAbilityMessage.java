package com.lgw.core.protocol;

/**
 * {@code USE_ABILITY}: a player uses an ability of their role (e.g. {@code NIGHT_KILL}).
 *
 * @param gameId   the game
 * @param playerId the player using the ability
 * @param ability  name of the ability (see {@code LIST_ROLES})
 * @param target   targeted player, if the ability needs one
 */
public record UseAbilityMessage(String gameId, String playerId, String ability, String target)
        implements IncomingMessage {
}
