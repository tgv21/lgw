package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link Ability#TELEPORT}: during the night, sends every living player of a place (the user included, if they stand
 * there), each on their own, to a random other place that is not full. Whoever finds every other place full stays.
 */
final class TeleportAbility extends PhaseAbility {

    TeleportAbility() {
        super(Ability.TELEPORT, Phase.NIGHT);
    }

    @Override
    protected EventOutcome useDuringPhase(AbilityContext context, Player trickster, AbilityTarget target) {
        String place = target.place();
        if (place == null) {
            return EventOutcome.rejected("TELEPORT needs a place");
        }
        if (!context.occupancies().containsKey(place)) {
            return EventOutcome.rejected("unknown place: " + place);
        }
        List<PlayerId> inside = context.playersOn(place);
        List<GameUpdate> updates = new ArrayList<>();
        for (PlayerId player : inside) {
            context.teleport(player).ifPresent(to ->
                    updates.add(new GameUpdate.PlayerTeleported(trickster.id(), player, place, to)));
        }
        if (updates.isEmpty() && !inside.isEmpty()) {
            return EventOutcome.rejected("every other place is full");
        }
        // An empty place is a wasted use, not an error: a refusal would tell for free where nobody stands.
        updates.add(new GameUpdate.PlaceScattered(trickster.id(), place));
        return EventOutcome.applied(updates);
    }
}
