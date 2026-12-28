package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;

import java.util.Objects;

/**
 * Administration command: eliminates a player, whatever the phase or the place. Players kill
 * through their abilities instead ({@link UseAbilityEvent}).
 */
public record KillPlayerEvent(PlayerId target) implements GameEvent {

    public KillPlayerEvent {
        Objects.requireNonNull(target, "target");
    }
}
