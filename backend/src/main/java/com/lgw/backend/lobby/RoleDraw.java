package com.lgw.backend.lobby;

import com.lgw.backend.role.GameRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.random.RandomGenerator;

/**
 * Draws the roles of a game from the size of each team, when the host leaves them to chance.
 *
 * <p>Each player of a team gets one of its roles, all as likely. A role with a power is drawn once, as long as others
 * are left; the simple villagers and werewolves may be drawn again and again.
 */
final class RoleDraw {

    /** The roles without a power of their own, that several players may have. */
    private static final Set<String> COMMON = Set.of(LobbyService.VILLAGER, LobbyService.WEREWOLF);

    private final RandomGenerator random;

    RoleDraw(RandomGenerator random) {
        this.random = random;
    }

    /**
     * @param teams number of players per base team
     * @param roles every role of the core
     * @return number of players per role, only the roles drawn
     * @throws IllegalArgumentException if a team with players has no role
     */
    Map<String, Integer> draw(Map<String, Integer> teams, List<GameRole> roles) {
        Map<String, Integer> composition = new TreeMap<>();
        teams.forEach((team, players) -> {
            List<String> all = roles.stream().filter(role -> role.baseTeam().equals(team)).map(GameRole::name).toList();
            if (players > 0 && all.isEmpty()) {
                throw new IllegalArgumentException("no role in the team " + team);
            }
            List<String> left = new ArrayList<>();
            for (int i = 0; i < players; i++) {
                if (left.isEmpty()) {
                    left.addAll(all);
                }
                String drawn = left.get(random.nextInt(left.size()));
                if (!COMMON.contains(drawn)) {
                    left.remove(drawn);
                }
                composition.merge(drawn, 1, Integer::sum);
            }
        });
        return composition;
    }
}
