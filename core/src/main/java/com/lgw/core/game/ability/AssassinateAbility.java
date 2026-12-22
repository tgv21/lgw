package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.role.Ability;

import java.util.Optional;

/**
 * {@link Ability#ASSASSINATE}: during the night, kills at once another living player on the same place.
 * The victim leaves no corpse ({@link DeathCause#ASSASSIN}). A bodyguard does not protect from it. How
 * often it may be used is up to the role (the assassin: once a night, never two nights in a row).
 */
final class AssassinateAbility extends TargetedAbility {

    AssassinateAbility() {
        super(Ability.ASSASSINATE, Phase.NIGHT, false);
    }

    @Override
    protected EventOutcome useOn(AbilityContext context, Player assassin, Player target) {
        Optional<String> elsewhere = notOnSamePlace(context, assassin, target);
        if (elsewhere.isPresent()) {
            return EventOutcome.rejected(elsewhere.get());
        }
        return new EventOutcome(true, null, context.kill(assassin.id(), target.id(), DeathCause.ASSASSIN));
    }
}
