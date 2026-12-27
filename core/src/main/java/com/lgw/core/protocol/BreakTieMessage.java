package com.lgw.core.protocol;

/**
 * {@code BREAK_TIE}: the mayor chooses who is eliminated ({@code target}) among the most voted players of a tied vote.
 */
public record BreakTieMessage(String gameId, String playerId, String target) implements IncomingMessage {
}
