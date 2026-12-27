package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

/**
 * {@link Ability#COUNT_PLAYERS}: during the night, tells how many living players stand on each place
 * (the user included, on theirs), but not who. Takes no target: a given target is ignored.
 */
final class CountPlayersAbility extends PhaseAbility {

    CountPlayersAbility() {
        super(Ability.COUNT_PLAYERS, Phase.NIGHT);
    }

    @Override
    protected EventOutcome useDuringPhase(AbilityContext context, Player user, AbilityTarget target) {
        return EventOutcome.applied(new GameUpdate.PlayersCounted(user.id(), context.occupancies()));
    }
}
