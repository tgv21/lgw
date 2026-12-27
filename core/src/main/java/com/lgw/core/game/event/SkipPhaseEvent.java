package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;

import java.util.Objects;

/**
 * A living player votes to skip the rest of the current phase, or withdraws their vote. The phase ends at once when
 * every living player wants it.
 *
 * @param player the player voting
 * @param skip   whether they want to skip the phase ({@code false}: they withdraw their vote)
 */
public record SkipPhaseEvent(PlayerId player, boolean skip) implements GameEvent {

    public SkipPhaseEvent {
        Objects.requireNonNull(player, "player");
    }
}
