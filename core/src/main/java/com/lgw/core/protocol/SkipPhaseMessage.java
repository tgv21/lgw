package com.lgw.core.protocol;

/**
 * {@code SKIP_PHASE}: a living player votes to skip the rest of the current phase, or withdraws their vote.
 *
 * @param gameId   the game
 * @param playerId the player voting
 * @param skip     {@code true} to vote, {@code false} to withdraw
 */
public record SkipPhaseMessage(String gameId, String playerId, Boolean skip) implements IncomingMessage {
}
