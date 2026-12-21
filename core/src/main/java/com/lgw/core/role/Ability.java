package com.lgw.core.role;

import java.util.Optional;

/**
 * Capabilities a role may grant. The rules of each ability are enforced by the game.
 */
public enum Ability {

    /** Kill a living player standing on the same place, during the night. */
    NIGHT_KILL("Kill a living player standing on the same place as you, during the night."),

    /** Vote against a living player during the day; the most voted player is eliminated at its end. */
    VOTE("Vote against another living player during the day. At the end of the day, the most voted player"
            + " is eliminated by the village (nobody on a tie). Voting again replaces your vote.");

    private final String description;

    Ability(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }

    /**
     * Resolves an ability from its protocol name (exact, case-sensitive match).
     */
    public static Optional<Ability> fromName(String name) {
        if (name == null) {
            return Optional.empty();
        }
        for (Ability ability : values()) {
            if (ability.name().equals(name)) {
                return Optional.of(ability);
            }
        }
        return Optional.empty();
    }
}
