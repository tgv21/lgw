package com.lgw.core.game.ability;

import com.lgw.core.domain.Phase;
import com.lgw.core.domain.PlayerId;
import com.lgw.core.game.Player;
import com.lgw.core.game.event.GameUpdate;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * An ability the game applies on its own, at given moments of the game: each hook does nothing by
 * default, a passive ability only overrides the moments it reacts to.
 */
public non-sealed interface PassiveAbility extends AbilityRule {

    /**
     * A new phase started (after the end of the previous one). Called for every player of a role
     * granting the ability, dead or alive, so that a temporary effect is always undone as it was done.
     *
     * @param owner the player
     * @param phase the phase that starts
     */
    default void onPhaseStarted(Player owner, Phase phase) {
    }

    /**
     * A new phase started, and every player was told so ({@link #onPhaseStarted}). Only called for a
     * living owner whose ability was not revoked.
     *
     * @param context the game, in the new phase
     * @return updates to report after the phase change
     */
    default List<GameUpdate> afterPhaseStarted(Player owner, Phase phase, AbilityContext context) {
        return List.of();
    }

    /**
     * A night ends: the marks of the werewolves are final, nobody died of them yet. Only called for a
     * living owner whose ability was not revoked.
     *
     * @param marks the markers of each marked player (only living markers and targets)
     * @return updates to report before the deaths of the night
     */
    default List<GameUpdate> onNightEnded(Player owner, Map<PlayerId, List<PlayerId>> marks) {
        return List.of();
    }

    /**
     * The owner (alive, ability not revoked) just used one of their active abilities.
     *
     * @param update one of the updates of that use
     * @return updates to add after those of the use
     */
    default List<GameUpdate> afterUse(Player owner, GameUpdate update) {
        return List.of();
    }

    /**
     * The village is about to eliminate the owner (alive, ability not revoked) at the end of the day.
     *
     * @return what happens instead of the death, empty to let the owner die
     */
    default Optional<List<GameUpdate>> onVotedOut(Player owner) {
        return Optional.empty();
    }
}
