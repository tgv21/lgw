package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.Optional;

/**
 * {@link Ability#GUESS}: during the night, guesses the role (exact role name) of another living player,
 * wherever they stand. A right guess kills the player when the night ends ({@link DeathCause#KIRA}), if
 * both are still alive then; the user only learns it at dawn.
 */
final class GuessAbility extends PhaseAbility {

    GuessAbility() {
        super(Ability.GUESS, Phase.NIGHT);
    }

    @Override
    protected EventOutcome useDuringPhase(AbilityContext context, Player user, AbilityTarget target) {
        Optional<String> invalid = TargetedAbility.invalidTarget(context, ability(), user, target.player(), false);
        if (invalid.isPresent()) {
            return EventOutcome.rejected(invalid.get());
        }
        if (target.role() == null || target.role().isBlank()) {
            return EventOutcome.rejected(ability() + " needs a role");
        }
        Player guessed = context.player(target.player()).orElseThrow();
        if (guessed.role().name().equals(target.role())) {
            context.scheduleDawnKill(user.id(), guessed.id(), DeathCause.KIRA);
        }
        return EventOutcome.applied(new GameUpdate.RoleGuessed(user.id(), guessed.id(), target.role()));
    }
}
