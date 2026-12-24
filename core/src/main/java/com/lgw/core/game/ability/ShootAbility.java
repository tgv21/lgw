package com.lgw.core.game.ability;

import com.lgw.core.domain.GameTime;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.DeathCause;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.role.Ability;

import java.util.Objects;
import java.util.Optional;

/**
 * {@link Ability#SHOOT}: only once dead, kills at once a living player, wherever they stand
 * ({@link DeathCause#HUNTER}, with a corpse). Usable during the phase of the death and the phase after it,
 * day or night. How often it may be used is up to the role (the hunter: once a game).
 */
final class ShootAbility implements ActiveAbility {

    @Override
    public Ability ability() {
        return Ability.SHOOT;
    }

    @Override
    public boolean usableWhenDead() {
        return true;
    }

    @Override
    public EventOutcome use(AbilityContext context, Player hunter, AbilityTarget target) {
        Objects.requireNonNull(context, "context");
        if (hunter.isAlive()) {
            return EventOutcome.rejected(ability() + " can only be used after your death");
        }
        Optional<GameTime> death = context.deathTimeOf(hunter.id());
        if (death.isEmpty() || context.time().compareTo(death.get().next()) > 0) {
            return EventOutcome.rejected(ability() + " can only be used until the end of the phase after your death");
        }
        Optional<String> invalid = TargetedAbility.invalidTarget(context, ability(), hunter, target.player(), false);
        if (invalid.isPresent()) {
            return EventOutcome.rejected(invalid.get());
        }
        return new EventOutcome(true, null, context.kill(hunter.id(), target.player(), DeathCause.HUNTER));
    }
}
