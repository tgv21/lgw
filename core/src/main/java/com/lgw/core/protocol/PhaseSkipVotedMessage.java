package com.lgw.core.protocol;

/**
 * {@code PHASE_SKIP_VOTED}: a vote to skip the phase (or its withdrawal) was accepted. The vote is anonymous: the
 * player is named for the backend, which must not tell the others.
 *
 * @param gameId   the game
 * @param playerId the player who voted
 * @param skip     whether they now want to skip the phase
 */
public record PhaseSkipVotedMessage(String gameId, String playerId, boolean skip) implements OutgoingMessage {
}
