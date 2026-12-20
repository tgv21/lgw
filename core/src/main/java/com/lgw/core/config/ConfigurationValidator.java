package com.lgw.core.config;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks that a {@link GameConfiguration} is legal before a game is started.
 *
 * <p>Rules:
 * <ul>
 *   <li>a game id is provided;</li>
 *   <li>at least one player, no missing id, no duplicate id;</li>
 *   <li>every team of the composition has a strictly positive player count;</li>
 *   <li>at least {@value #MIN_TEAMS} different teams (otherwise the game would already be over);</li>
 *   <li>the composition accounts for exactly as many players as provided.</li>
 * </ul>
 */
public final class ConfigurationValidator {

    public static final int MIN_TEAMS = 2;

    public void validate(GameConfiguration configuration) throws InvalidConfigurationException {
        if (configuration == null) {
            throw new InvalidConfigurationException("configuration is missing");
        }
        if (configuration.gameId() == null) {
            throw new InvalidConfigurationException("game id is missing");
        }
        validatePlayers(configuration.players());
        int composedPlayers = validateComposition(configuration.teamComposition());
        int providedPlayers = configuration.players().size();
        if (composedPlayers != providedPlayers) {
            throw new InvalidConfigurationException("team composition accounts for " + composedPlayers
                    + " players but " + providedPlayers + " players were provided");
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
    private static int validateComposition(Map<Team, Integer> composition) throws InvalidConfigurationException {
        if (composition == null || composition.isEmpty()) {
            throw new InvalidConfigurationException("team composition is empty");
        }
        int total = 0;
        for (Map.Entry<Team, Integer> entry : composition.entrySet()) {
            if (entry.getKey() == null) {
                throw new InvalidConfigurationException("team composition contains a missing team");
            }
            Integer count = entry.getValue();
            if (count == null || count <= 0) {
                throw new InvalidConfigurationException(
                        "team " + entry.getKey() + " must have a positive player count");
            }
            total += count;
        }
        if (composition.size() < MIN_TEAMS) {
            throw new InvalidConfigurationException("at least " + MIN_TEAMS + " teams are required");
        }
        return total;
    }
}
