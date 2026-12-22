package com.lgw.core.game;

import com.lgw.core.domain.GameTime;
import com.lgw.core.domain.PlayerId;

import java.util.Objects;

/**
 * The corpse a dead player leaves on the place where they died (unless the cause of death leaves none,
 * see {@link com.lgw.core.game.event.DeathCause#leavesCorpse()}). It lies there for one day: it
 * disappears when the phase of the death starts again on the next day.
 *
 * @param player the dead player
 * @param place  where they died
 * @param since  when they died
 */
public record Corpse(PlayerId player, String place, GameTime since) {

    public Corpse {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(place, "place");
        Objects.requireNonNull(since, "since");
    }

    /**
     * @return the moment the corpse disappears: the same phase, on the next day
     */
    public GameTime expiresAt() {
        return new GameTime(since.day() + 1, since.phase());
    }

    /**
     * @return whether the corpse is gone at {@code now}
     */
    public boolean expiredAt(GameTime now) {
        GameTime end = expiresAt();
        return now.day() > end.day() || (now.day() == end.day() && now.phase().ordinal() >= end.phase().ordinal());
    }
}
