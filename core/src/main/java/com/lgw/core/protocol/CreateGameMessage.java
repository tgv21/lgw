package com.lgw.core.protocol;

import java.util.List;
import java.util.Map;

/**
 * {@code CREATE_GAME}: asks the core to validate a configuration and start a game.
 *
 * @param gameId               unique id of the game
 * @param map                  name of the map set to play on (see {@code LIST_MAPS})
 * @param players              unique ids of the players
 * @param roles                number of players per role name, e.g. {@code {"villager": 3, "werewolf": 2}}
 *                             (see {@code LIST_ROLES})
 * @param phaseDurationSeconds duration of a day and of a night, in seconds (strictly positive)
 */
public record CreateGameMessage(String gameId, String map, List<String> players, Map<String, Integer> roles,
                                Integer phaseDurationSeconds) implements IncomingMessage {
}
