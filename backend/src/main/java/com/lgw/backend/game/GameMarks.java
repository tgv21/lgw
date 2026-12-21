package com.lgw.backend.game;

import java.util.List;
import java.util.Map;

/**
 * The marks of the werewolves during the current night, as the core reports them ({@code GET_MARKS}). When the
 * night ends, the player marked by the most werewolves dies (a draw among the tied players); the marks are then
 * cleared. Only the marks of living werewolves on living players are listed.
 *
 * @param gameId game id
 * @param phase  phase when the core answered: {@link Phase#DAY} (no marks) or {@link Phase#NIGHT}
 * @param day    number of the current day
 * @param marks  the werewolves who marked each player (player id → werewolf ids), only marked players
 */
public record GameMarks(String gameId, Phase phase, int day, Map<String, List<String>> marks) {
}
