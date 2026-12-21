package com.lgw.core.role;

import com.lgw.core.domain.Team;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A role a player is given at the start of a game.
 *
 * <p>The base team is only the team the player starts in: the current team of a player is kept
 * apart from their role, because it may change during the game.
 *
 * @param name      unique name of the role, used in the game composition
 * @param baseTeam  team of the player at the start of the game
 * @param abilities capabilities the role grants, each with its usage limit
 */
public record Role(String name, Team baseTeam, List<AbilityGrant> abilities) {

    public Role {
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("role name must not be blank");
        }
        Objects.requireNonNull(baseTeam, "baseTeam");
        abilities = List.copyOf(abilities);
        if (abilities.stream().map(AbilityGrant::ability).distinct().count() != abilities.size()) {
            throw new IllegalArgumentException("role " + name + " lists an ability twice");
        }
    }

    public boolean has(Ability ability) {
        return grant(ability).isPresent();
    }

    /**
     * @return how the role grants the ability, empty if it does not
     */
    public Optional<AbilityGrant> grant(Ability ability) {
        return abilities.stream().filter(grant -> grant.ability() == ability).findFirst();
    }
}
