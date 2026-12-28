package com.lgw.core.config;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the core needs to start a game, as sent by the backend.
 *
 * <p>This is raw input: it is not guaranteed to be legal. Use {@link ConfigurationValidator}
 * before starting a game. Collections are defensively copied and unmodifiable (null entries are
 * preserved so the validator can report them).
 *
 * @param gameId               unique id of the game
 * @param mapName              name of the map set to play on
 * @param players              unique ids of the players taking part in the game
 * @param roleComposition      number of players per role name (e.g. villager=3, werewolf=2)
 * @param phaseDurationSeconds duration of a day and of a night, in seconds (at least 60)
 * @param moveCooldownSeconds  minimum delay between two moves of the same player, in seconds (from 1 to
 *                             {@code phaseDurationSeconds}), or {@code null} for the default one (20)
 * @param randomCouple         whether two players drawn at random are lovers from the start, without a cupid
 */
public record GameConfiguration(GameId gameId, String mapName, List<PlayerId> players,
                                Map<String, Integer> roleComposition, Integer phaseDurationSeconds,
                                Integer moveCooldownSeconds, boolean randomCouple) {

    public GameConfiguration {
        players = players == null ? null : Collections.unmodifiableList(new ArrayList<>(players));
        roleComposition = roleComposition == null
                ? null
                : Collections.unmodifiableMap(new LinkedHashMap<>(roleComposition));
    }

    /** Without a random couple. */
    public GameConfiguration(GameId gameId, String mapName, List<PlayerId> players,
                             Map<String, Integer> roleComposition, Integer phaseDurationSeconds,
                             Integer moveCooldownSeconds) {
        this(gameId, mapName, players, roleComposition, phaseDurationSeconds, moveCooldownSeconds, false);
    }

    /** With the default move cooldown. */
    public GameConfiguration(GameId gameId, String mapName, List<PlayerId> players,
                             Map<String, Integer> roleComposition, Integer phaseDurationSeconds) {
        this(gameId, mapName, players, roleComposition, phaseDurationSeconds, null);
    }
}
