package com.lgw.core.protocol;

import java.util.Map;

/**
 * {@code GAME_CREATED}: the game is running.
 *
 * @param gameId               the game
 * @param map                  name of the map set of the game
 * @param roles                role name of each player id
 * @param teams                team name of each player id (base team of their role)
 * @param speeds               speed of each player id (default speed of their role): moves allowed per phase
 * @param positions            starting place of each player id
 * @param phase                phase at the start ({@code DAY})
 * @param day                  number of the day at the start (1)
 * @param phaseDurationSeconds duration of a day and of a night, in seconds
 * @param moveCooldownSeconds  minimum delay between two moves of the same player, in seconds
 */
public record GameCreatedMessage(String gameId, String map, Map<String, String> roles, Map<String, String> teams,
                                 Map<String, Integer> speeds, Map<String, String> positions, String phase, int day,
                                 long phaseDurationSeconds, long moveCooldownSeconds)
        implements OutgoingMessage {
}
