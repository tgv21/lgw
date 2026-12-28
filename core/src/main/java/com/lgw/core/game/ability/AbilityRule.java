package com.lgw.core.game.ability;

import com.lgw.core.role.Ability;

/**
 * What an {@link Ability} does in a game: either used by the player ({@link ActiveAbility}) or applied
 * by the game on its own ({@link PassiveAbility}).
 */
public sealed interface AbilityRule permits ActiveAbility, PassiveAbility {

    /**
     * @return the ability this rule implements
     */
    Ability ability();
}
