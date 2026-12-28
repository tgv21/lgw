package com.lgw.core.role;

import com.lgw.core.domain.GameTime;

import java.util.List;

/**
 * How often a player may use an ability of their role.
 *
 * <p>A limit only looks at the past uses of one player for one ability: implement this interface
 * (or extend {@link CountingLimit} for "at most N uses per window") to add a new kind of limit.
 */
public interface UsageLimit {

    /**
     * @param pastUses when the player already used the ability, oldest first
     * @param now      the current moment of the game
     * @return how many more times the ability may be used now ({@link Integer#MAX_VALUE} if unlimited)
     */
    int remainingUses(List<GameTime> pastUses, GameTime now);

    /**
     * @return the limit in a few words, for the protocol and rejection reasons (e.g. {@code 1 per phase})
     */
    String description();

    default boolean allows(List<GameTime> pastUses, GameTime now) {
        return remainingUses(pastUses, now) > 0;
    }

    /** No limit. */
    static UsageLimit unlimited() {
        return Unlimited.INSTANCE;
    }

    /** At most {@code maxUses} uses during each phase (one day, or one night). */
    static UsageLimit perPhase(int maxUses) {
        return new PerPhaseLimit(maxUses);
    }

    /**
     * At most once during each phase, and never during the same phase of two days in a row (e.g. not
     * on two nights in a row).
     */
    static UsageLimit everyOtherPhase() {
        return EveryOtherPhaseLimit.INSTANCE;
    }

    /** At most {@code maxUses} uses during the whole game. */
    static UsageLimit perGame(int maxUses) {
        return new PerGameLimit(maxUses);
    }
}
