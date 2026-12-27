package com.lgw.core.protocol;

/**
 * {@code PLAYER_TELEPORTED}: a trickster werewolf sent a player to a random place. The teleported player knows
 * it, but not who did it; the trickster is not told where they landed.
 *
 * @param gameId   the game
 * @param playerId the trickster werewolf
 * @param target   the teleported player
 * @param from     the place they left
 * @param to       the place they are now on
 */
public record PlayerTeleportedMessage(String gameId, String playerId, String target, String from, String to)
        implements OutgoingMessage {
}
