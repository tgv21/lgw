package com.lgw.core.protocol;

/**
 * {@code CORPSE_REMOVED}: a corpse disappeared, one day after the death (sent right after the
 * {@code PHASE_CHANGED} of the phase that removes it). For the whole village.
 *
 * @param gameId   the game
 * @param playerId the dead player
 * @param place    where the corpse lay
 */
public record CorpseRemovedMessage(String gameId, String playerId, String place) implements OutgoingMessage {
}
