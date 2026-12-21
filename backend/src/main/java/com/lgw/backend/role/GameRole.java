package com.lgw.backend.role;

import com.lgw.backend.core.protocol.CoreEvent;
import java.util.List;

/**
 * A role, as known by the core and sent to the frontend.
 *
 * @param name      name of the role, lower case ({@code villager}, {@code werewolf}): the key of a composition
 * @param baseTeam  team of the player at the start of the game ({@code VILLAGER}, {@code WEREWOLF})
 * @param abilities what the role may do during the game
 */
public record GameRole(String name, String baseTeam, List<Ability> abilities) {

    public GameRole {
        abilities = abilities == null ? List.of() : List.copyOf(abilities);
    }

    /**
     * @param name        name of the ability ({@code NIGHT_KILL}), to give to {@code POST /api/games/{id}/abilities}
     * @param description what the ability does
     * @param limit       how often the role may use it, e.g. {@code 1 per phase}
     */
    public record Ability(String name, String description, String limit) {
    }

    /** Builds the role from the core's {@code ROLE_LIST}. */
    public static GameRole from(CoreEvent.RoleList.RoleSummary summary) {
        return new GameRole(summary.name(), summary.baseTeam(),
                summary.abilities() == null ? List.of() : summary.abilities().stream()
                        .map(ability -> new Ability(ability.name(), ability.description(), ability.limit()))
                        .toList());
    }
}
