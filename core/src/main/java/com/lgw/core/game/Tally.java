package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;

import java.util.List;
import java.util.Map;

/**
 * Helpers shared by the counts of the game (votes of the day, marks of the night).
 */
final class Tally {

    private Tally() {
    }

    /**
     * @return the players with the highest count, in the order of {@code counts}; empty if there is no count
     */
    static List<PlayerId> leaders(Map<PlayerId, Integer> counts) {
        int max = counts.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        if (max == 0) {
            return List.of();
        }
        return counts.entrySet().stream()
                .filter(entry -> entry.getValue() == max)
                .map(Map.Entry::getKey)
                .toList();
    }
}
