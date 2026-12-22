package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

/**
 * {@link Ability#MARK}: during the night, a living player on the same place, at most once by each
 * marker. The mark stays if the target moves away afterwards.
 */
final class MarkAbility extends TargetedAbility {

    MarkAbility() {
        super(Ability.MARK, Phase.NIGHT, false);
    }

    @Override
    protected EventOutcome useOn(AbilityContext context, Player marker, Player target) {
        String place = context.positionOf(marker.id()).orElseThrow();
        if (!place.equals(context.positionOf(target.id()).orElseThrow())) {
            return EventOutcome.rejected("player " + target.id() + " is not on the same place");
        }
        if (!context.mark(marker.id(), target.id())) {
            return EventOutcome.rejected("player " + target.id() + " is already marked by " + marker.id());
        }
        return EventOutcome.applied(new GameUpdate.PlayerMarked(marker.id(), target.id()));
    }
}
