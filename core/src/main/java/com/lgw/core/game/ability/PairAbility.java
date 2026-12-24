package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.role.Ability;

import java.util.Optional;

/**
 * {@link Ability#PAIR}: during the first night, makes two different living players (the user included),
 * wherever they stand, the lovers of a new couple, which the user then joins (unless already in a
 * couple). A player already in a couple cannot be chosen.
 */
final class PairAbility extends PhaseAbility {

    /** The only day whose night allows a pairing. */
    static final int PAIRING_DAY = 1;

    PairAbility() {
        super(Ability.PAIR, Phase.NIGHT);
    }

    @Override
    protected Optional<String> unavailable(AbilityContext context) {
        return context.day() != PAIRING_DAY
                ? Optional.of(ability() + " can only be used during the first night")
                : Optional.empty();
    }

    @Override
    protected EventOutcome useDuringPhase(AbilityContext context, Player user, AbilityTarget target) {
        Optional<String> invalid = TargetedAbility.invalidTarget(context, ability(), user, target.player(), true);
        if (invalid.isPresent()) {
            return EventOutcome.rejected(invalid.get());
        }
        if (target.secondPlayer() == null) {
            return EventOutcome.rejected(ability() + " needs a second target");
        }
        invalid = TargetedAbility.invalidTarget(context, ability(), user, target.secondPlayer(), true);
        if (invalid.isPresent()) {
            return EventOutcome.rejected(invalid.get());
        }
        if (target.player().equals(target.secondPlayer())) {
            return EventOutcome.rejected("the two lovers must be different players");
        }
        for (PlayerId lover : new PlayerId[]{target.player(), target.secondPlayer()}) {
            if (context.player(lover).orElseThrow().couple().isPresent()) {
                return EventOutcome.rejected("player " + lover + " is already in a couple");
            }
        }
        return new EventOutcome(true, null, context.formCouple(user.id(), target.player(), target.secondPlayer()));
    }
}
