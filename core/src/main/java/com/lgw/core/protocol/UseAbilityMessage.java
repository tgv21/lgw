package com.lgw.core.protocol;

/**
 * {@code USE_ABILITY}: a player uses an ability of their role (e.g. {@code MARK}).
 *
 * @param gameId       the game
 * @param playerId     the player using the ability
 * @param ability      name of the ability (see {@code LIST_ROLES})
 * @param target       targeted player, if the ability needs one
 * @param secondTarget second targeted player, if the ability needs two ({@code PAIR})
 * @param role         role name, if the ability needs one ({@code GUESS})
 * @param place        place of the map, if the ability needs one ({@code TELEPORT})
 */
public record UseAbilityMessage(String gameId, String playerId, String ability, String target, String secondTarget,
                                String role, String place) implements IncomingMessage {

    /**
     * An ability with at most one target.
     */
    public UseAbilityMessage(String gameId, String playerId, String ability, String target) {
        this(gameId, playerId, ability, target, null, null, null);
    }
}
