package com.lgw.core.domain;

import java.util.Optional;

/**
 * Teams a player can belong to. A game ends when only one side is left alive in the village: a side
 * is a team, except for {@link #SOLO}, whose players are each a side of their own, and {@link #COUPLE},
 * where each couple is a side of its own.
 */
public enum Team {
    VILLAGER,
    WEREWOLF,

    /**
     * Not a real team: every player of this team plays alone, against everyone else, other
     * {@code SOLO} players included. Used by the solo roles (e.g. the assassin).
     */
    SOLO,

    /**
     * Not a single team: the team of the members of a couple. Each couple is a side of its own, so two
     * couples never win together. Never the base team of a role: a player joins it during the game.
     */
    COUPLE;

    /**
     * @return whether the players of this team each play alone ({@link #SOLO})
     */
    public boolean isSolo() {
        return this == SOLO;
    }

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
