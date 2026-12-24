package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.role.Ability;

import java.util.Objects;

/**
 * A player uses an ability of their role.
 *
 * @param user         the player using the ability
 * @param ability      the ability used
 * @param target       the targeted player, {@code null} for an ability without target
 * @param secondTarget a second targeted player, {@code null} unless the ability needs two ({@code PAIR})
 * @param role         a role name, {@code null} unless the ability needs one ({@code GUESS})
 */
public record UseAbilityEvent(PlayerId user, Ability ability, PlayerId target, PlayerId secondTarget, String role)
        implements GameEvent {

    public UseAbilityEvent {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(ability, "ability");
    }

    /**
     * An ability with at most one target.
     */
    public UseAbilityEvent(PlayerId user, Ability ability, PlayerId target) {
        this(user, ability, target, null, null);
    }
}
