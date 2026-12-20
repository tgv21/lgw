package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;

import java.util.Objects;

/**
 * Eliminates a player. No initiator: the target simply dies if the rules allow it.
 */
public record KillPlayerEvent(PlayerId target) implements GameEvent {

    public KillPlayerEvent {
        Objects.requireNonNull(target, "target");
    }
}
