package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.Optional;

/**
 * {@link Ability#PROTECT}: during the day, protects a living player (the bodyguard included) on the
 * same place, from the werewolves of the following night. Not the same player two days in a row.
 */
final class ProtectAbility extends TargetedAbility {

    ProtectAbility() {
        super(Ability.PROTECT, Phase.DAY, true);
    }

    @Override
    protected EventOutcome useOn(AbilityContext context, Player protector, Player target) {
        Optional<String> elsewhere = notOnSamePlace(context, protector, target);
        if (elsewhere.isPresent()) {
            return EventOutcome.rejected(elsewhere.get());
        }
        if (context.protectedTheDayBefore(protector.id()).filter(target.id()::equals).isPresent()) {
            return EventOutcome.rejected("player " + target.id() + " cannot be protected two days in a row");
        }
        context.protect(protector.id(), target.id());
        return EventOutcome.applied(new GameUpdate.PlayerProtected(protector.id(), target.id()));
    }
}
