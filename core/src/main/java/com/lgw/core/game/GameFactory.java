package com.lgw.core.game;

import com.lgw.core.config.GameConfiguration;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.map.SpawnAssigner;

import java.time.InstantSource;
import java.util.Map;
import java.util.Objects;

/**
 * Builds a ready-to-run game from a validated configuration: gives the teams and places the players
 * on the spawn points of the chosen map.
 */
public final class GameFactory {

    private final TeamAssigner teamAssigner;
    private final SpawnAssigner spawnAssigner;
    private final MapCatalog maps;
    private final InstantSource clock;

    public GameFactory(TeamAssigner teamAssigner, SpawnAssigner spawnAssigner, MapCatalog maps, InstantSource clock) {
        this.teamAssigner = Objects.requireNonNull(teamAssigner, "teamAssigner");
        this.spawnAssigner = Objects.requireNonNull(spawnAssigner, "spawnAssigner");
        this.maps = Objects.requireNonNull(maps, "maps");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * @param configuration a configuration already checked by the validator
     * @throws IllegalArgumentException if the map is unknown or does not support the player count
     */
    public Game create(GameConfiguration configuration) {
        MapDefinition map = maps.find(configuration.mapName())
                .orElseThrow(() -> new IllegalArgumentException("unknown map: " + configuration.mapName()));
        Map<PlayerId, Team> teams = teamAssigner.assign(configuration);
        Map<PlayerId, String> positions = spawnAssigner.assign(map, configuration.players());
        return new Game(configuration.gameId(), teams, map, positions, clock);
    }
}
