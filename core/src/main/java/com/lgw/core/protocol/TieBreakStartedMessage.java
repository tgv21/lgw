package com.lgw.core.protocol;

import java.util.List;

/**
 * {@code TIE_BREAK_STARTED}: the vote of the day is tied, the mayor {@code playerId} has {@code durationSeconds} to
 * choose who is eliminated among {@code tied}. The {@code VOTE_RESULT} follows their choice, or the end of that time.
 */
public record TieBreakStartedMessage(String gameId, String playerId, List<String> tied, long durationSeconds) implements OutgoingMessage {
}
