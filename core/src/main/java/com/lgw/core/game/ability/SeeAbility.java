package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

/**
 * {@link Ability#SEE}: during the day, learns the role of another living player, wherever they stand.
 */
final class SeeAbility extends TargetedAbility {

    SeeAbility() {
        super(Ability.SEE, Phase.DAY, false);
    }

    @Override
    protected EventOutcome useOn(AbilityContext context, Player seer, Player target) {
        return EventOutcome.applied(new GameUpdate.RoleSeen(seer.id(), target.id(), target.role().name()));
    }
}
