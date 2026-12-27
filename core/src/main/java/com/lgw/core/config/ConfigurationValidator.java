package com.lgw.core.config;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;
import com.lgw.core.map.MapCatalog;
import com.lgw.core.map.MapDefinition;
import com.lgw.core.role.Ability;
import com.lgw.core.role.Role;
import com.lgw.core.role.RoleCatalog;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Checks that a {@link GameConfiguration} is legal before a game is started.
 *
 * <p>Rules:
 * <ul>
 *   <li>a game id is provided;</li>
 *   <li>at least one player, no missing id, no duplicate id;</li>
 *   <li>every role of the composition exists and has a strictly positive player count;</li>
 *   <li>the players form at least {@value #MIN_TEAMS} sides (otherwise the game would already be over):
 *       a side is a base team, except that every player of a {@link Team#SOLO} role is a side of their
 *       own;</li>
 *   <li>the composition accounts for exactly as many players as provided;</li>
 *   <li>a random couple needs at least {@value #MIN_PLAYERS_WITH_A_COUPLE} players (otherwise everybody would be on its
 *       side) and no role forming couples ({@link Ability#PAIR});</li>
 *   <li>the phase duration is at least {@value #MIN_PHASE_DURATION_SECONDS} seconds (by default);</li>
 *   <li>the move cooldown, if chosen, is between {@value #MIN_MOVE_COOLDOWN_SECONDS} second and the
 *       phase duration;</li>
 *   <li>the map set exists and has spawn points for this number of players.</li>
 * </ul>
 */
public final class ConfigurationValidator {

    public static final int MIN_TEAMS = 2;

    /** Fewest players of a game with a random couple: the two lovers, and somebody against them. */
    public static final int MIN_PLAYERS_WITH_A_COUPLE = 3;

    /** Shortest allowed duration of a day and of a night, in seconds. */
    public static final int MIN_PHASE_DURATION_SECONDS = 60;

    /** Shortest allowed delay between two moves of a player, in seconds. */
    public static final int MIN_MOVE_COOLDOWN_SECONDS = 1;

    private final MapCatalog maps;
    private final RoleCatalog roles;
    private final int minPhaseDurationSeconds;

    /**
     * Requires phases of at least {@value #MIN_PHASE_DURATION_SECONDS} seconds.
     */
    public ConfigurationValidator(MapCatalog maps, RoleCatalog roles) {
        this(maps, roles, MIN_PHASE_DURATION_SECONDS);
    }

    /**
     * @param minPhaseDurationSeconds shortest allowed phase duration, in seconds (strictly positive)
     */
    public ConfigurationValidator(MapCatalog maps, RoleCatalog roles, int minPhaseDurationSeconds) {
        this.maps = Objects.requireNonNull(maps, "maps");
        this.roles = Objects.requireNonNull(roles, "roles");
        if (minPhaseDurationSeconds < 1) {
            throw new IllegalArgumentException("minPhaseDurationSeconds must be strictly positive: "
                    + minPhaseDurationSeconds);
        }
        this.minPhaseDurationSeconds = minPhaseDurationSeconds;
    }

    public void validate(GameConfiguration configuration) throws InvalidConfigurationException {
        if (configuration == null) {
            throw new InvalidConfigurationException("configuration is missing");
        }
        if (configuration.gameId() == null) {
            throw new InvalidConfigurationException("game id is missing");
        }
        validatePlayers(configuration.players());
        int composedPlayers = validateComposition(configuration.roleComposition());
        int providedPlayers = configuration.players().size();
        if (composedPlayers != providedPlayers) {
            throw new InvalidConfigurationException("role composition accounts for " + composedPlayers
                    + " players but " + providedPlayers + " players were provided");
        }
        if (configuration.randomCouple()) {
            validateRandomCouple(configuration.roleComposition(), providedPlayers);
        }
        validatePhaseDuration(configuration.phaseDurationSeconds());
        validateMoveCooldown(configuration.moveCooldownSeconds(), configuration.phaseDurationSeconds());
        validateMap(configuration.mapName(), providedPlayers);
    }

    private void validateRandomCouple(Map<String, Integer> composition, int players) throws InvalidConfigurationException {
        if (players < MIN_PLAYERS_WITH_A_COUPLE) {
            throw new InvalidConfigurationException("a random couple needs at least " + MIN_PLAYERS_WITH_A_COUPLE
                    + " players");
        }
        for (String name : composition.keySet()) {
            if (roles.find(name).orElseThrow().has(Ability.PAIR)) {
                throw new InvalidConfigurationException("a random couple cannot be drawn with the role " + name);
            }
        }
    }

    private static void validatePlayers(List<PlayerId> players) throws InvalidConfigurationException {
        if (players == null || players.isEmpty()) {
            throw new InvalidConfigurationException("player list is empty");
        }
        Set<PlayerId> seen = new HashSet<>();
        for (PlayerId player : players) {
            if (player == null) {
                throw new InvalidConfigurationException("player list contains a missing id");
            }
            if (!seen.add(player)) {
                throw new InvalidConfigurationException("duplicate player id: " + player);
            }
        }
    }

    /**
     * @return the total number of players described by the composition
     */
    private int validateComposition(Map<String, Integer> composition) throws InvalidConfigurationException {
        if (composition == null || composition.isEmpty()) {
            throw new InvalidConfigurationException("role composition is empty");
        }
        int total = 0;
        Set<Team> baseTeams = EnumSet.noneOf(Team.class);
        int soloPlayers = 0;
        for (Map.Entry<String, Integer> entry : composition.entrySet()) {
            String name = entry.getKey();
            if (name == null) {
                throw new InvalidConfigurationException("role composition contains a missing role");
            }
            Role role = roles.find(name)
                    .orElseThrow(() -> new InvalidConfigurationException("unknown role: " + name));
            Integer count = entry.getValue();
            if (count == null || count <= 0) {
                throw new InvalidConfigurationException("role " + name + " must have a positive player count");
            }
            if (role.baseTeam().isSolo()) {
                soloPlayers += count;
            } else {
                baseTeams.add(role.baseTeam());
            }
            total += count;
        }
        if (baseTeams.size() + soloPlayers < MIN_TEAMS) {
            throw new InvalidConfigurationException("at least " + MIN_TEAMS + " teams are required");
        }
        return total;
    }

    private void validatePhaseDuration(Integer seconds) throws InvalidConfigurationException {
        if (seconds == null) {
            throw new InvalidConfigurationException("phase duration is missing");
        }
        if (seconds < minPhaseDurationSeconds) {
            throw new InvalidConfigurationException("phase duration must be at least "
                    + minPhaseDurationSeconds + " seconds");
        }
    }

    private static void validateMoveCooldown(Integer seconds, int phaseDurationSeconds)
            throws InvalidConfigurationException {
        if (seconds == null) {
            return; // the default one
        }
        if (seconds < MIN_MOVE_COOLDOWN_SECONDS || seconds > phaseDurationSeconds) {
            throw new InvalidConfigurationException("move cooldown must be between "
                    + MIN_MOVE_COOLDOWN_SECONDS + " and " + phaseDurationSeconds
                    + " seconds (the phase duration)");
        }
    }

    private void validateMap(String mapName, int playerCount) throws InvalidConfigurationException {
        if (mapName == null || mapName.isBlank()) {
            throw new InvalidConfigurationException("map is missing");
        }
        MapDefinition map = maps.find(mapName)
                .orElseThrow(() -> new InvalidConfigurationException("unknown map: " + mapName));
        if (!map.supports(playerCount)) {
            throw new InvalidConfigurationException("map " + mapName + " does not support " + playerCount
                    + " players (supported: " + map.supportedPlayerCounts() + ")");
        }
    }
}
