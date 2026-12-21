package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.role.Ability;

import java.util.Objects;

/**
 * A player uses an ability of their role.
 *
 * @param user    the player using the ability
 * @param ability the ability used
 * @param target  the targeted player, {@code null} for an ability without target
 */
public record UseAbilityEvent(PlayerId user, Ability ability, PlayerId target) implements GameEvent {

    public UseAbilityEvent {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(ability, "ability");
    }
}
