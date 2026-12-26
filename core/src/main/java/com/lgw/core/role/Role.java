package com.lgw.core.role;

import com.lgw.core.domain.Team;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * A role a player is given at the start of a game.
 *
 * <p>The base team and the default speed are only the team and the speed the player starts with:
 * the current team and speed of a player are kept apart from their role, because they may change
 * during the game.
 *
 * @param name         unique name of the role, used in the game composition
 * @param baseTeam     team of the player at the start of the game
 * @param defaultSpeed speed of the player at the start of the game: number of moves allowed per phase
 *                     (zero or more)
 * @param packages     what a player of the role is (e.g. a werewolf), whatever their team
 * @param ownAbilities capabilities the role grants on top of its packages, each with its usage limit
 */
public record Role(String name, Team baseTeam, int defaultSpeed, List<AbilityPackage> packages,
                   List<AbilityGrant> ownAbilities) {

    public Role {
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("role name must not be blank");
        }
        Objects.requireNonNull(baseTeam, "baseTeam");
        if (defaultSpeed < 0) {
            throw new IllegalArgumentException("role " + name + " has a negative default speed: " + defaultSpeed);
        }
        packages = List.copyOf(packages);
        ownAbilities = List.copyOf(ownAbilities);
        List<AbilityGrant> all = allAbilities(packages, ownAbilities);
        if (all.stream().map(AbilityGrant::ability).distinct().count() != all.size()) {
            throw new IllegalArgumentException("role " + name + " lists an ability twice");
        }
    }

    /** A role without package. */
    public Role(String name, Team baseTeam, int defaultSpeed, List<AbilityGrant> abilities) {
        this(name, baseTeam, defaultSpeed, List.of(), abilities);
    }

    private static List<AbilityGrant> allAbilities(List<AbilityPackage> packages, List<AbilityGrant> ownAbilities) {
        return Stream.concat(packages.stream().flatMap(granted -> granted.abilities().stream()), ownAbilities.stream())
                .toList();
    }

    /**
     * @return every ability the role grants: those of its packages, then its own ones
     */
    public List<AbilityGrant> abilities() {
        return allAbilities(packages, ownAbilities);
    }

    public boolean has(Ability ability) {
        return grant(ability).isPresent();
    }

    /**
     * @return how the role grants the ability, empty if it does not
     */
    public Optional<AbilityGrant> grant(Ability ability) {
        return abilities().stream().filter(grant -> grant.ability() == ability).findFirst();
    }
}
