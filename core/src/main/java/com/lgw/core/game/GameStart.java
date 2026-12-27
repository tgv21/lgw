package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.role.Role;

import java.time.Duration;
import java.util.Map;

/**
 * State of a game when it starts.
 *
 * @param gameId        the game
 * @param mapName       name of the map set used by the game
 * @param roles         role of each player, in configuration order
 * @param teams         team of each player (base team of their role), in configuration order
 * @param speeds        speed of each player (default speed of their role), in configuration order
 * @param positions     starting place of each player, in configuration order
 * @param phase         phase at the start ({@link Phase#DAY})
 * @param day           number of the day at the start (1)
 * @param phaseDuration duration of a day and of a night
 * @param moveCooldown  minimum delay between two moves of the same player
 */
public record GameStart(GameId gameId, String mapName, Map<PlayerId, Role> roles, Map<PlayerId, Team> teams,
                        Map<PlayerId, Integer> speeds, Map<PlayerId, String> positions, Phase phase, int day,
                        Duration phaseDuration, Duration moveCooldown) {
}
