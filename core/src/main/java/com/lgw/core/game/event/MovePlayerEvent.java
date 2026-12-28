package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;

import java.util.Objects;

/**
 * A player decides to move to another place of the map.
 *
 * @param player      the moving player
 * @param destination name of the place to go to
 */
public record MovePlayerEvent(PlayerId player, String destination) implements GameEvent {

    public MovePlayerEvent {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(destination, "destination");
    }
}
