package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

/**
 * {@link Ability#INFECT}: during the night, without target: when the night ends, if the user is still
 * alive, the victim of the werewolves is infected (joins the werewolves) instead of killed. How often it
 * may be used is up to the role (the infect father: once a game).
 */
final class InfectAbility extends PhaseAbility {

    InfectAbility() {
        super(Ability.INFECT, Phase.NIGHT);
    }

    @Override
    protected EventOutcome useDuringPhase(AbilityContext context, Player user, AbilityTarget target) {
        context.armInfection(user.id());
        return EventOutcome.applied(new GameUpdate.InfectionArmed(user.id()));
    }
}
