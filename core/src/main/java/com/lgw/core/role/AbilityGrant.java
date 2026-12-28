package com.lgw.core.role;

import java.util.Objects;

/**
 * An ability given by a role, with how often the role may use it. The same ability may be granted
 * with different limits by different roles. A {@linkplain Ability#passive() passive} ability is never
 * used by the player, so it is always granted {@linkplain UsageLimit#unlimited() unlimited}.
 *
 * @param ability the ability
 * @param limit   how often a player of the role may use it
 */
public record AbilityGrant(Ability ability, UsageLimit limit) {

    public AbilityGrant {
        Objects.requireNonNull(ability, "ability");
        Objects.requireNonNull(limit, "limit");
        if (ability.passive() && limit != UsageLimit.unlimited()) {
            throw new IllegalArgumentException("passive ability " + ability + " cannot have a usage limit");
        }
    }

    public static AbilityGrant unlimited(Ability ability) {
        return new AbilityGrant(ability, UsageLimit.unlimited());
    }

    /**
     * @param ability a passive ability, applied by the game without being used
     * @throws IllegalArgumentException if the ability is not passive
     */
    public static AbilityGrant passive(Ability ability) {
        if (!ability.passive()) {
            throw new IllegalArgumentException("ability " + ability + " is not passive");
        }
        return unlimited(ability);
    }
}
