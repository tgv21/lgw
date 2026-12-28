package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;

import java.util.Objects;

/**
 * The mayor chooses which of the most voted players is eliminated, after a tie. The day then ends at once.
 *
 * @param mayor  the player choosing
 * @param target one of the tied players (possibly the mayor)
 */
public record BreakTieEvent(PlayerId mayor, PlayerId target) implements GameEvent {

    public BreakTieEvent {
        Objects.requireNonNull(mayor, "mayor");
        Objects.requireNonNull(target, "target");
    }
}
