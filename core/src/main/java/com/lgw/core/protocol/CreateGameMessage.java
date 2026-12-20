package com.lgw.core.protocol;

import java.util.List;
import java.util.Map;

/**
 * {@code CREATE_GAME}: asks the core to validate a configuration and start a game.
 *
 * @param gameId  unique id of the game
 * @param map     name of the map set to play on (see {@code LIST_MAPS})
 * @param players unique ids of the players
 * @param teams   number of players per team name, e.g. {@code {"VILLAGER": 3, "WEREWOLF": 2}}
 */
public record CreateGameMessage(String gameId, String map, List<String> players, Map<String, Integer> teams)
        implements IncomingMessage {
}
