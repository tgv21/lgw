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
 * @param phaseDurationSeconds duration of a day and of a night, in seconds (at least 60)
 * @param moveCooldownSeconds  minimum delay between two moves of the same player, in seconds (from 1 to
 *                             {@code phaseDurationSeconds}); optional, 20 by default
 * @param randomCouple         whether two players drawn at random are lovers from the start, without a cupid;
 *                             optional, {@code false} by default
 */
public record CreateGameMessage(String gameId, String map, List<String> players, Map<String, Integer> roles,
                                Integer phaseDurationSeconds, Integer moveCooldownSeconds, Boolean randomCouple)
        implements IncomingMessage {

    /** Without a random couple. */
    public CreateGameMessage(String gameId, String map, List<String> players, Map<String, Integer> roles,
                             Integer phaseDurationSeconds, Integer moveCooldownSeconds) {
        this(gameId, map, players, roles, phaseDurationSeconds, moveCooldownSeconds, null);
    }

    /** With the default move cooldown. */
    public CreateGameMessage(String gameId, String map, List<String> players, Map<String, Integer> roles,
                             Integer phaseDurationSeconds) {
        this(gameId, map, players, roles, phaseDurationSeconds, null);
    }
}
