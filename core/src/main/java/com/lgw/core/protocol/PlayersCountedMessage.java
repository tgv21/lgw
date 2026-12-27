package com.lgw.core.protocol;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@code PLAYERS_COUNTED}: how many living players stand on each place, at the time of the request.
 * For the player who used {@code COUNT_PLAYERS} only.
 *
 * @param gameId   the game
 * @param playerId the player who asked
 * @param counts   number of living players on every place (0 included), in map order
 */
public record PlayersCountedMessage(String gameId, String playerId, Map<String, Integer> counts)
        implements OutgoingMessage {

    public PlayersCountedMessage {
        counts = Collections.unmodifiableMap(new LinkedHashMap<>(counts));
    }
}
