package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;

import java.util.Map;

/**
 * State of a game when it starts: teams and starting places.
 *
 * @param gameId      the game
 * @param mapName     name of the map set used by the game
 * @param assignments team of each player, in configuration order
 * @param positions   starting place of each player, in configuration order
 */
public record GameStart(GameId gameId, String mapName, Map<PlayerId, Team> assignments,
                        Map<PlayerId, String> positions) {
}
