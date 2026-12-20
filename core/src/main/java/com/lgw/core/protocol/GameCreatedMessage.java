package com.lgw.core.protocol;

import java.util.Map;

/**
 * {@code GAME_CREATED}: the game is running; gives the team and the starting place of each player.
 *
 * @param gameId      the game
 * @param map         name of the map set of the game
 * @param assignments team name of each player id
 * @param positions   starting place of each player id
 */
public record GameCreatedMessage(String gameId, String map, Map<String, String> assignments,
                                 Map<String, String> positions) implements OutgoingMessage {
}
