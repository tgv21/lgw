package com.lgw.core.protocol;

/**
 * {@code CORPSE_APPEARED}: a dead player left a corpse on the place where they died; it lies there for
 * one day. Sent right after the {@code PLAYER_KILLED} of that death. For the whole village.
 *
 * @param gameId   the game
 * @param playerId the dead player
 * @param place    where the corpse lies
 */
public record CorpseAppearedMessage(String gameId, String playerId, String place) implements OutgoingMessage {
}
