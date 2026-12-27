package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

/**
 * {@link Ability#TELEPORT}: during the night, sends another living player, wherever they stand, to a random
 * place that is not full.
 */
final class TeleportAbility extends TargetedAbility {

    TeleportAbility() {
        super(Ability.TELEPORT, Phase.NIGHT, false);
    }

    @Override
    protected EventOutcome useOn(AbilityContext context, Player trickster, Player target) {
        String from = context.positionOf(target.id()).orElseThrow();
        return context.teleport(target.id())
                .map(to -> EventOutcome.applied(
                        new GameUpdate.PlayerTeleported(trickster.id(), target.id(), from, to)))
                .orElseGet(() -> EventOutcome.rejected("every other place is full"));
    }
}
