package com.lgw.core.game.ability;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;

/**
 * An ability the player uses ({@code USE_ABILITY}). The game has already checked that the user is
 * alive (unless the ability is {@linkplain #usableWhenDead() usable when dead}), that they hold the
 * ability, that it was not revoked and that its usage limit allows it; the rule checks the rest and
 * applies it.
 *
 * <p>Most rules extend {@link PhaseAbility} (usable during one phase) or {@link TargetedAbility}
 * (usable during one phase, on a living player).
 */
public non-sealed interface ActiveAbility extends AbilityRule {

    /**
     * @param target what the user aims at (each part may be missing)
     * @return the decision; when accepted, the use is counted against the usage limit
     */
    EventOutcome use(AbilityContext context, Player user, AbilityTarget target);

    /**
     * Uses the ability on a single player.
     *
     * @param target the targeted player, {@code null} if none was given
     */
    default EventOutcome use(AbilityContext context, Player user, PlayerId target) {
        return use(context, user, AbilityTarget.of(target));
    }

    /**
     * @return whether a dead player may use the ability (then the rule checks whether the user is dead)
     */
    default boolean usableWhenDead() {
        return false;
    }
}
