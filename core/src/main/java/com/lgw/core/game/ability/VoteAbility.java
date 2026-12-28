package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.EventOutcome;
import com.lgw.core.game.event.GameUpdate;
import com.lgw.core.role.Ability;

/**
 * {@link Ability#VOTE}: during the day, for another living player, wherever they stand: on day 1 to elect
 * them mayor, from day {@value #FIRST_VOTE_DAY} to eliminate them. The ballot stays secret until the end of the day; voting again replaces it.
 */
public final class VoteAbility extends TargetedAbility {

    /** First day whose vote eliminates a player: the vote of day 1 elects the mayor. */
    public static final int FIRST_VOTE_DAY = 2;

    VoteAbility() {
        super(Ability.VOTE, Phase.DAY, false);
    }

    @Override
    protected EventOutcome useOn(AbilityContext context, Player voter, Player target) {
        context.castVote(voter.id(), target.id());
        return EventOutcome.applied(new GameUpdate.VoteCast(voter.id()));
    }
}
