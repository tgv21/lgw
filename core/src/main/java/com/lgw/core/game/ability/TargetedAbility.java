package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.role.Ability;

import java.util.Optional;

/**
 * An active ability usable during one phase on a living player: the target must be given, exist, be
 * alive and, unless allowed, not be the user.
 */
public abstract class TargetedAbility extends PhaseAbility {

    private final boolean selfTargetAllowed;

    /**
     * @param selfTargetAllowed whether the user may target themselves
     */
    protected TargetedAbility(Ability ability, Phase phase, boolean selfTargetAllowed) {
        super(ability, phase);
        this.selfTargetAllowed = selfTargetAllowed;
    }

    public final boolean selfTargetAllowed() {
        return selfTargetAllowed;
    }

    @Override
    protected final EventOutcome useDuringPhase(AbilityContext context, Player user, PlayerId targetId) {
        if (targetId == null) {
            return EventOutcome.rejected(ability() + " needs a target");
        }
        Optional<Player> target = context.player(targetId);
        if (target.isEmpty()) {
            return EventOutcome.rejected("unknown player: " + targetId);
        }
        if (!selfTargetAllowed && target.get() == user) {
            return EventOutcome.rejected("a player cannot target themselves");
        }
        if (!target.get().isAlive()) {
            return EventOutcome.rejected("player " + targetId + " is already dead");
        }
        return useOn(context, user, target.get());
    }

    /**
     * @return why the target cannot be reached because it does not stand on the place of the user,
     *         empty if both stand on the same place
     */
    protected static Optional<String> notOnSamePlace(AbilityContext context, Player user, Player target) {
        Optional<String> place = context.positionOf(user.id());
        return place.isPresent() && place.equals(context.positionOf(target.id()))
                ? Optional.empty()
                : Optional.of("player " + target.id() + " is not on the same place");
    }

    /**
     * Uses the ability on a valid target.
     */
    protected abstract EventOutcome useOn(AbilityContext context, Player user, Player target);
}
