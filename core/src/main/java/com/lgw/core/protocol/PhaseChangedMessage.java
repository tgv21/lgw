package com.lgw.core.protocol;

/**
 * {@code PHASE_CHANGED}: day became night or night became day.
 *
 * @param gameId the game
 * @param phase  the new phase: {@code DAY} or {@code NIGHT}
 * @param day    number of the current day (the night belongs to the day before it)
 */
public record PhaseChangedMessage(String gameId, String phase, int day) implements OutgoingMessage {
}
