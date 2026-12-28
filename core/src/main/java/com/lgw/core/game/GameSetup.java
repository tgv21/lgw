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
 * @param moveCooldown  minimum delay between two moves of the same player (strictly positive, at most
 *                      {@code phaseDuration})
 * @param randomCouple  whether two players drawn at random are lovers from the start (see {@link Game#drawCouple()})
 */
public record GameSetup(GameId gameId, Map<PlayerId, Role> roles, MapDefinition map,
                        Map<PlayerId, String> positions, Duration phaseDuration, Duration moveCooldown,
                        boolean randomCouple) {

    public GameSetup {
        Objects.requireNonNull(gameId, "gameId");
        Objects.requireNonNull(roles, "roles");
        Objects.requireNonNull(map, "map");
        Objects.requireNonNull(positions, "positions");
        Objects.requireNonNull(phaseDuration, "phaseDuration");
        Objects.requireNonNull(moveCooldown, "moveCooldown");
        if (roles.isEmpty()) {
            throw new IllegalArgumentException("a game needs at least one player");
        }
        if (!roles.keySet().equals(positions.keySet())) {
            throw new IllegalArgumentException("every player needs exactly one starting place");
        }
        if (!phaseDuration.isPositive()) {
            throw new IllegalArgumentException("phase duration must be strictly positive");
        }
        if (!moveCooldown.isPositive() || moveCooldown.compareTo(phaseDuration) > 0) {
            throw new IllegalArgumentException("move cooldown must be strictly positive and at most the phase duration");
        }
        Map<PlayerId, String> ordered = new LinkedHashMap<>();
        for (PlayerId player : roles.keySet()) {
            ordered.put(player, positions.get(player));
        }
        roles = Collections.unmodifiableMap(new LinkedHashMap<>(roles));
        positions = Collections.unmodifiableMap(ordered);
    }

    /** Without a random couple. */
    public GameSetup(GameId gameId, Map<PlayerId, Role> roles, MapDefinition map, Map<PlayerId, String> positions,
                     Duration phaseDuration, Duration moveCooldown) {
        this(gameId, roles, map, positions, phaseDuration, moveCooldown, false);
    }

    /** With the {@linkplain MovementRules#defaultCooldown(Duration) default move cooldown}. */
    public GameSetup(GameId gameId, Map<PlayerId, Role> roles, MapDefinition map, Map<PlayerId, String> positions,
                     Duration phaseDuration) {
        this(gameId, roles, map, positions, phaseDuration, MovementRules.defaultCooldown(phaseDuration));
    }
}
