package com.lgw.core.protocol;

import java.util.List;
import java.util.Map;

/**
 * {@code MARKS}: the current marks of the werewolves, answer to {@code GET_MARKS}.
 *
 * @param gameId the game
 * @param phase  current phase: {@code DAY} (no marks) or {@code NIGHT}
 * @param day    number of the current day
 * @param marks  the werewolves who marked each player (player id → marker ids), only marked players
 */
public record MarksMessage(String gameId, String phase, int day, Map<String, List<String>> marks)
        implements OutgoingMessage {
}
