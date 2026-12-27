package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.Optional;

/**
 * {@link Ability#SEE}: during the day, learns the role of another living player on the same place.
 */
final class SeeAbility extends TargetedAbility {

    SeeAbility() {
        super(Ability.SEE, Phase.DAY, false);
    }

    @Override
    protected EventOutcome useOn(AbilityContext context, Player seer, Player target) {
        Optional<String> elsewhere = notOnSamePlace(context, seer, target);
        if (elsewhere.isPresent()) {
            return EventOutcome.rejected(elsewhere.get());
        }
        return EventOutcome.applied(new GameUpdate.RoleSeen(seer.id(), target.id(), target.role().name()));
    }
}
