package com.lgw.core.game;

import com.lgw.core.domain.GameId;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.role.Role;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Everything decided before a game starts.
 *
 * @param gameId        id of the game
 * @param roles         role of each player, in configuration order (non-empty)
 * @param map           map set of the game
 * @param positions     starting place of each player (same players as {@code roles})
 * @param phaseDuration duration of a day and of a night (strictly positive)
 */
public record GameSetup(GameId gameId, Map<PlayerId, Role> roles, MapDefinition map,
                        Map<PlayerId, String> positions, Duration phaseDuration) {

    public GameSetup {
        Objects.requireNonNull(gameId, "gameId");
        Objects.requireNonNull(roles, "roles");
        Objects.requireNonNull(map, "map");
        Objects.requireNonNull(positions, "positions");
        Objects.requireNonNull(phaseDuration, "phaseDuration");
        if (roles.isEmpty()) {
            throw new IllegalArgumentException("a game needs at least one player");
        }
        if (!roles.keySet().equals(positions.keySet())) {
            throw new IllegalArgumentException("every player needs exactly one starting place");
        }
        if (!phaseDuration.isPositive()) {
            throw new IllegalArgumentException("phase duration must be strictly positive");
        }
        Map<PlayerId, String> ordered = new LinkedHashMap<>();
        for (PlayerId player : roles.keySet()) {
            ordered.put(player, positions.get(player));
        }
        roles = Collections.unmodifiableMap(new LinkedHashMap<>(roles));
        positions = Collections.unmodifiableMap(ordered);
    }
}
