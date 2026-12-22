package com.lgw.core.game.ability;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;

/**
 * An ability the player uses ({@code USE_ABILITY}). The game has already checked that the user is
 * alive, that their role grants the ability, that it was not revoked and that its usage limit allows
 * it; the rule checks the rest and applies it.
 *
 * <p>Most rules extend {@link PhaseAbility} (usable during one phase) or {@link TargetedAbility}
 * (usable during one phase, on a living player).
 */
public non-sealed interface ActiveAbility extends AbilityRule {

    /**
     * @param target the targeted player, {@code null} if none was given
     * @return the decision; when accepted, the use is counted against the usage limit
     */
    EventOutcome use(AbilityContext context, Player user, PlayerId target);
}
