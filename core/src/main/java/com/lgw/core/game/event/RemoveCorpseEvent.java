package com.lgw.core.game.event;

import com.lgw.core.domain.PlayerId;

import java.util.Objects;

/**
 * A corpse is taken away before its time (the backend had it reported): the dead player can no longer be brought back
 * to life.
 *
 * @param player the dead player
 */
public record RemoveCorpseEvent(PlayerId player) implements GameEvent {

    public RemoveCorpseEvent {
        Objects.requireNonNull(player, "player");
    }
}
