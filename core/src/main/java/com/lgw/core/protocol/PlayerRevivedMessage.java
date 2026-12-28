package com.lgw.core.protocol;

/**
 * {@code PLAYER_REVIVED}: a dead player came back to life on the place of their corpse, which is gone.
 * For the whole village.
 *
 * @param gameId    the game
 * @param reviverId the player who used {@code RESURRECT}
 * @param playerId  the player back to life
 * @param place     where they stand
 */
public record PlayerRevivedMessage(String gameId, String reviverId, String playerId, String place)
        implements OutgoingMessage {
}
