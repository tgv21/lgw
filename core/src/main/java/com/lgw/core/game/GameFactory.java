package com.lgw.core.game;

import com.lgw.core.config.GameConfiguration;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.map.SpawnAssigner;
import com.lgw.core.role.Role;
import com.lgw.core.role.RoleCatalog;

import java.time.Duration;
import java.time.InstantSource;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Builds a ready-to-run game from a validated configuration: gives the roles and places the players
 * on the spawn points of the chosen map.
 */
public final class GameFactory {

    private final RoleAssigner roleAssigner;
    private final SpawnAssigner spawnAssigner;
    private final MapCatalog maps;
    private final RoleCatalog roles;
    private final InstantSource clock;

    public GameFactory(RoleAssigner roleAssigner, SpawnAssigner spawnAssigner, MapCatalog maps, RoleCatalog roles,
                       InstantSource clock) {
        this.roleAssigner = Objects.requireNonNull(roleAssigner, "roleAssigner");
        this.spawnAssigner = Objects.requireNonNull(spawnAssigner, "spawnAssigner");
        this.maps = Objects.requireNonNull(maps, "maps");
        this.roles = Objects.requireNonNull(roles, "roles");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * @param configuration a configuration already checked by the validator
     * @throws IllegalArgumentException if the map or a role is unknown, or the map does not support
     *                                  the player count
     */
    public Game create(GameConfiguration configuration) {
        MapDefinition map = maps.find(configuration.mapName())
                .orElseThrow(() -> new IllegalArgumentException("unknown map: " + configuration.mapName()));
        Map<Role, Integer> composition = new LinkedHashMap<>();
        configuration.roleComposition().forEach((name, count) -> composition.put(
                roles.find(name).orElseThrow(() -> new IllegalArgumentException("unknown role: " + name)), count));
        Map<PlayerId, Role> playerRoles = roleAssigner.assign(configuration.players(), composition);
        Map<PlayerId, String> positions = spawnAssigner.assign(map, configuration.players());
        Duration phaseDuration = Duration.ofSeconds(configuration.phaseDurationSeconds());
        return new Game(new GameSetup(configuration.gameId(), playerRoles, map, positions, phaseDuration), clock);
    }
}
