package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;

import java.util.Objects;

/**
 * The dead mayor, once their corpse is gone, chooses the living player who becomes mayor.
 *
 * @param mayor     the dead mayor
 * @param successor the next mayor
 */
public record NameSuccessorEvent(PlayerId mayor, PlayerId successor) implements GameEvent {

    public NameSuccessorEvent {
        Objects.requireNonNull(mayor, "mayor");
        Objects.requireNonNull(successor, "successor");
    }
}
