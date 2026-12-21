package com.lgw.core.role;

import java.util.Objects;

/**
 * An ability given by a role, with how often the role may use it. The same ability may be granted
 * with different limits by different roles.
 *
 * @param ability the ability
 * @param limit   how often a player of the role may use it
 */
public record AbilityGrant(Ability ability, UsageLimit limit) {

    public AbilityGrant {
        Objects.requireNonNull(ability, "ability");
        Objects.requireNonNull(limit, "limit");
    }

    public static AbilityGrant unlimited(Ability ability) {
        return new AbilityGrant(ability, UsageLimit.unlimited());
    }
}
