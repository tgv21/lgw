package com.lgw.core.game.ability;

import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Corpse;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.role.Ability;

import java.util.Objects;
import java.util.Optional;

/**
 * {@link Ability#RESURRECT}: at any moment, brings back to life a dead player whose corpse lies on the
 * place of the user. The player stands up there, with their role, team and speed; their corpse is gone.
 * How often it may be used is up to the role (the witch: once a game).
 */
final class ResurrectAbility implements ActiveAbility {

    @Override
    public Ability ability() {
        return Ability.RESURRECT;
    }

    @Override
    public EventOutcome use(AbilityContext context, Player user, AbilityTarget target) {
        Objects.requireNonNull(context, "context");
        PlayerId targetId = target.player();
        if (targetId == null) {
            return EventOutcome.rejected(ability() + " needs a target");
        }
        Optional<Player> dead = context.player(targetId);
        if (dead.isEmpty()) {
            return EventOutcome.rejected("unknown player: " + targetId);
        }
        if (dead.get().isAlive()) {
            return EventOutcome.rejected("player " + targetId + " is alive");
        }
        Optional<Corpse> corpse = context.corpseOf(targetId);
        if (corpse.isEmpty()) {
            return EventOutcome.rejected("player " + targetId + " left no corpse");
        }
        String place = corpse.get().place();
        if (!context.positionOf(user.id()).filter(place::equals).isPresent()) {
            return EventOutcome.rejected("the corpse of " + targetId + " is not on your place");
        }
        if (context.isFull(place)) {
            return EventOutcome.rejected("place " + place + " is full");
        }
        return EventOutcome.applied(context.revive(user.id(), targetId));
    }
}
