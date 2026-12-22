package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.role.Ability;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * An active ability usable during one phase only (every day, or every night).
 */
public abstract class PhaseAbility implements ActiveAbility {

    private final Ability ability;
    private final Phase phase;

    protected PhaseAbility(Ability ability, Phase phase) {
        this.ability = Objects.requireNonNull(ability, "ability");
        this.phase = Objects.requireNonNull(phase, "phase");
        if (ability.passive()) {
            throw new IllegalArgumentException("ability " + ability + " is passive");
        }
    }

    @Override
    public final Ability ability() {
        return ability;
    }

    /**
     * @return the phase during which the ability may be used
     */
    public final Phase phase() {
        return phase;
    }

    @Override
    public final EventOutcome use(AbilityContext context, Player user, PlayerId target) {
        if (context.phase() != phase) {
            return EventOutcome.rejected(ability + " can only be used during the "
                    + phase.name().toLowerCase(Locale.ROOT));
        }
        Optional<String> unavailable = unavailable(context);
        if (unavailable.isPresent()) {
            return EventOutcome.rejected(unavailable.get());
        }
        return useDuringPhase(context, user, target);
    }

    /**
     * Extra condition on the moment, checked right after the phase (none by default).
     *
     * @return why the ability cannot be used now, empty if it can
     */
    protected Optional<String> unavailable(AbilityContext context) {
        return Optional.empty();
    }

    /**
     * Uses the ability, during its phase.
     */
    protected abstract EventOutcome useDuringPhase(AbilityContext context, Player user, PlayerId target);
}
