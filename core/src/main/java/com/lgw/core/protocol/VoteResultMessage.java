package com.lgw.core.protocol;

import java.util.Map;

/**
 * {@code VOTE_RESULT}: the day is over, its votes are revealed. Sent before the {@code PLAYER_KILLED}
 * of the eliminated player and the {@code PHASE_CHANGED} to the night.
 *
 * @param gameId       the game
 * @param day          number of the day that ends
 * @param votes        number of votes against each player who got at least one (player id → count)
 * @param eliminatedId the only most voted player, {@code null} if nobody voted or on a tie
 */
public record VoteResultMessage(String gameId, int day, Map<String, Integer> votes, String eliminatedId)
        implements OutgoingMessage {
}
