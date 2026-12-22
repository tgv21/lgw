package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

/**
 * {@link Ability#SPOT_LONERS}: during the night, lists the places where exactly one living player
 * stands (the user included, if alone). Takes no target: a given target is ignored.
 */
final class SpotLonersAbility extends PhaseAbility {

    SpotLonersAbility() {
        super(Ability.SPOT_LONERS, Phase.NIGHT);
    }

    @Override
    protected EventOutcome useDuringPhase(AbilityContext context, Player user, PlayerId target) {
        return EventOutcome.applied(new GameUpdate.LonersSpotted(user.id(), context.placesWithOccupancy(1)));
    }
}
