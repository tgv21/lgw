package com.lgw.backend.role;

import com.lgw.backend.core.protocol.CoreEvent;
import java.util.List;

/**
 * A role, as known by the core and sent to the frontend.
 *
 * @param name         name of the role, lower case ({@code villager}, {@code werewolf}): the key of a composition
 * @param baseTeam     team of the player at the start of the game ({@code VILLAGER}, {@code WEREWOLF}, {@code SOLO})
 * @param defaultSpeed speed of the player at the start of the game: how many times they may move per day and per
 *                     night; {@code null} if the core did not say
 * @param abilities    what the role may do during the game
 */
public record GameRole(String name, String baseTeam, Integer defaultSpeed, List<Ability> abilities) {

    /** Team of the roles that play alone (the assassin): every such player is a side of their own. */
    public static final String SOLO = "SOLO";

    /** The passive ability of the werewolves: +1 speed during the night. */
    public static final String NIGHT_SPEED = "NIGHT_SPEED";

    public GameRole {
        abilities = abilities == null ? List.of() : List.copyOf(abilities);
    }

    /** A role without default speed. */
    public GameRole(String name, String baseTeam, List<Ability> abilities) {
        this(name, baseTeam, null, abilities);
    }

    /** Whether the players of this role each play alone ({@link #SOLO}). */
    public boolean solo() {
        return SOLO.equals(baseTeam);
    }

    /** Whether the role has the ability {@code name}, active or passive. */
    public boolean has(String ability) {
        return abilities.stream().anyMatch(candidate -> candidate.name().equals(ability));
    }

    /**
     * @param name        name of the ability ({@code MARK}), to give to {@code POST /api/games/{id}/abilities}
     * @param description what the ability does
     * @param limit       how often the role may use it, e.g. {@code 1 per phase}; {@code passive} for a passive one
     * @param passive     whether the game applies it on its own ({@code NIGHT_SPEED}): it cannot be used
     */
    public record Ability(String name, String description, String limit, boolean passive) {

        /** An active ability. */
        public Ability(String name, String description, String limit) {
            this(name, description, limit, false);
        }
    }

    /** Builds the role from the core's {@code ROLE_LIST}. */
    public static GameRole from(CoreEvent.RoleList.RoleSummary summary) {
        return new GameRole(summary.name(), summary.baseTeam(), summary.defaultSpeed(),
                summary.abilities() == null ? List.of() : summary.abilities().stream()
                        .map(ability -> new Ability(ability.name(), ability.description(), ability.limit(),
                                ability.passive()))
                        .toList());
    }
}
