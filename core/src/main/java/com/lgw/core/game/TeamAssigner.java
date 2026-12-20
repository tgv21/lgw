package com.lgw.core.game;

import com.lgw.core.config.GameConfiguration;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.domain.Team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Randomly gives a team to every player, following the team composition of the configuration.
 */
public final class TeamAssigner {

    private final RandomGenerator random;

    public TeamAssigner(RandomGenerator random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    /**
     * @param configuration a configuration already checked by the validator
     * @return the team of each player, in the order of the configuration's player list
     */
    public Map<PlayerId, Team> assign(GameConfiguration configuration) {
        List<Team> slots = new ArrayList<>();
        configuration.teamComposition().forEach((team, count) -> {
            for (int i = 0; i < count; i++) {
                slots.add(team);
            }
        });
        if (slots.size() != configuration.players().size()) {
            throw new IllegalArgumentException("team composition does not match the player count");
        }
        Collections.shuffle(slots, random);

        Map<PlayerId, Team> assignments = new LinkedHashMap<>();
        List<PlayerId> players = configuration.players();
        for (int i = 0; i < players.size(); i++) {
            assignments.put(players.get(i), slots.get(i));
        }
        return Collections.unmodifiableMap(assignments);
    }
}
