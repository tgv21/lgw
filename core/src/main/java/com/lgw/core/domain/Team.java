package com.lgw.core.domain;

import java.util.Optional;

/**
 * Teams a player can belong to. A game ends when only one team is left alive in the village.
 */
public enum Team {
    VILLAGER,
    WEREWOLF;

    /**
     * Resolves a team from its protocol name (exact, case-sensitive match).
     */
    public static Optional<Team> fromName(String name) {
        if (name == null) {
            return Optional.empty();
        }
        for (Team team : values()) {
            if (team.name().equals(name)) {
                return Optional.of(team);
            }
        }
        return Optional.empty();
    }
}
