package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

import java.util.Optional;

/**
 * {@link Ability#VOTE}: during the day (from day {@value #FIRST_VOTE_DAY}), against another living
 * player, wherever they stand. The ballot stays secret until the end of the day; voting again replaces it.
 */
public final class VoteAbility extends TargetedAbility {

    /** First day with a vote: there is no vote on day 1. */
    public static final int FIRST_VOTE_DAY = 2;

    VoteAbility() {
        super(Ability.VOTE, Phase.DAY, false);
    }

    @Override
    protected Optional<String> unavailable(AbilityContext context) {
        return context.day() < FIRST_VOTE_DAY
                ? Optional.of("there is no " + Ability.VOTE + " on the first day")
                : Optional.empty();
    }

    @Override
    protected EventOutcome useOn(AbilityContext context, Player voter, Player target) {
        context.castVote(voter.id(), target.id());
        return EventOutcome.applied(new GameUpdate.VoteCast(voter.id()));
    }
}
