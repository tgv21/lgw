package com.lgw.backend.lobby;

import com.lgw.backend.role.GameRole;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Draws a whole composition at random, balanced: the sum of the weights of its roles is close to 0.
 *
 * <p>The number of solo players is drawn first, and kept: the more players, the more of them. When there can only be one
 * werewolf, its role is drawn next, and kept too: the village adapts to it, else the strongest werewolves, the easiest to
 * balance, would come far more often than the others. Then compositions are drawn (a random number of werewolves, then the
 * roles, see {@link RoleDraw}) until one is within the tolerance; if none is after {@value #ATTEMPTS} draws, the closest
 * to 0 is taken. There is always at least one werewolf and one villager.
 */
final class BalancedDraw {

    private static final Logger log = LoggerFactory.getLogger(BalancedDraw.class);

    private static final String VILLAGERS = "VILLAGER";
    private static final String WEREWOLVES = "WEREWOLF";
    private static final int ATTEMPTS = 2000;

    private final CompositionProperties properties;
    private final RandomGenerator random;
    private final RoleDraw roleDraw;

    BalancedDraw(CompositionProperties properties, RandomGenerator random) {
        this.properties = properties;
        this.random = random;
        this.roleDraw = new RoleDraw(random);
    }

    /** Whether the roles with a weight are enough to draw from: some for the village, some for the werewolves. */
    boolean isPossible(List<GameRole> roles) {
        List<GameRole> weighted = weighted(roles);
        return has(weighted, VILLAGERS) && has(weighted, WEREWOLVES);
    }

    /**
     * @param players number of players, at least 2
     * @param roles   the roles to draw from
     * @return number of players per role, only the roles drawn
     * @throws IllegalArgumentException if there are too few players, or if it is not {@linkplain #isPossible possible}
     */
    Map<String, Integer> draw(int players, List<GameRole> roles) {
        if (players < 2 || !isPossible(roles)) {
            throw new IllegalArgumentException("cannot draw a balanced composition for " + players + " player(s)");
        }
        List<GameRole> weighted = weighted(roles);
        int mostWerewolves = Math.max(1, BigDecimal.valueOf(players)
                .divideToIntegralValue(properties.playersPerWerewolf()).intValue());
        int drawnSolos = has(weighted, GameRole.SOLO) ? drawSolos(players) : 0;
        if (mostWerewolves == 1) {
            weighted = withOneWerewolf(weighted);
        }

        Map<String, Integer> closest = null;
        for (int i = 0; i < ATTEMPTS; i++) {
            int werewolves = 1 + random.nextInt(mostWerewolves);
            // At least one villager.
            int solos = Math.min(drawnSolos, players - werewolves - 1);
            Map<String, Integer> teams = new TreeMap<>(Map.of(
                    VILLAGERS, players - werewolves - solos, WEREWOLVES, werewolves, GameRole.SOLO, solos));
            Map<String, Integer> drawn = roleDraw.draw(teams, weighted);
            if (closest == null || weight(drawn).abs().compareTo(weight(closest).abs()) < 0) {
                closest = drawn;
            }
            if (weight(closest).abs().compareTo(properties.tolerance()) <= 0) {
                return closest;
            }
        }
        log.info("No composition of {} players within {} of 0: the closest weighs {}",
                players, properties.tolerance(), weight(closest));
        return closest;
    }

    /** Each player has the same chance to play alone, up to a limit. */
    private int drawSolos(int players) {
        double chance = properties.soloChance().doubleValue();
        int solos = 0;
        for (int i = 0; i < players; i++) {
            if (random.nextDouble() < chance) {
                solos++;
            }
        }
        return Math.min(solos, players / properties.playersPerSolo());
    }

    /** The roles, with a single one left for the werewolves, all as likely. */
    private List<GameRole> withOneWerewolf(List<GameRole> roles) {
        List<GameRole> werewolves = roles.stream().filter(role -> role.baseTeam().equals(WEREWOLVES)).toList();
        GameRole drawn = werewolves.get(random.nextInt(werewolves.size()));
        return roles.stream().filter(role -> !role.baseTeam().equals(WEREWOLVES) || role == drawn).toList();
    }

    /** The sum of the weights of a composition. */
    BigDecimal weight(Map<String, Integer> composition) {
        return composition.entrySet().stream()
                .map(entry -> properties.weights().get(entry.getKey()).multiply(BigDecimal.valueOf(entry.getValue())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<GameRole> weighted(List<GameRole> roles) {
        return roles.stream().filter(role -> properties.weights().containsKey(role.name())).toList();
    }

    private static boolean has(List<GameRole> roles, String team) {
        return roles.stream().anyMatch(role -> role.baseTeam().equals(team));
    }

    /**
     * A misspelt role in the configuration would otherwise never be drawn, without a word.
     *
     * @param roles every role of the core
     */
    void warnAboutWeights(List<GameRole> roles) {
        List<String> names = roles.stream().map(GameRole::name).toList();
        List<String> unknown = properties.weights().keySet().stream().filter(name -> !names.contains(name)).sorted().toList();
        if (!unknown.isEmpty()) {
            log.warn("composition.yml gives a weight to unknown role(s): {}", unknown);
        }
    }
}
