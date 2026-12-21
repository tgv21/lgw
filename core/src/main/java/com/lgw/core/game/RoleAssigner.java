package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.role.Role;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Randomly gives a role to every player, following the role composition of the configuration.
 */
public final class RoleAssigner {

    private final RandomGenerator random;

    public RoleAssigner(RandomGenerator random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    /**
     * @param players     the players, in configuration order
     * @param composition number of players per role
     * @return the role of each player, in the order of {@code players}
     * @throws IllegalArgumentException if the composition does not match the number of players
     */
    public Map<PlayerId, Role> assign(List<PlayerId> players, Map<Role, Integer> composition) {
        List<Role> slots = new ArrayList<>();
        composition.forEach((role, count) -> {
            for (int i = 0; i < count; i++) {
                slots.add(role);
            }
        });
        if (slots.size() != players.size()) {
            throw new IllegalArgumentException("role composition does not match the player count");
        }
        Collections.shuffle(slots, random);

        Map<PlayerId, Role> assignments = new LinkedHashMap<>();
        for (int i = 0; i < players.size(); i++) {
            assignments.put(players.get(i), slots.get(i));
        }
        return Collections.unmodifiableMap(assignments);
    }
}
