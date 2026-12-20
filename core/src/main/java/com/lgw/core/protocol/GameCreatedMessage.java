package com.lgw.core.protocol;

import java.util.Map;

/**
 * {@code GAME_CREATED}: the game is running; gives the team of each player.
 *
 * @param gameId      the game
 * @param assignments team name of each player id
 */
public record GameCreatedMessage(String gameId, Map<String, String> assignments) implements OutgoingMessage {
}
