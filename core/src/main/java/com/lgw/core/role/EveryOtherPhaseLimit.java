package com.lgw.core.role;

import com.lgw.core.domain.GameTime;

import java.util.List;
import java.util.Objects;

/**
 * At most once during each phase, and not during the same phase of the previous day: an ability used
 * on night 2 can be used again on night 4 at the earliest.
 */
final class EveryOtherPhaseLimit implements UsageLimit {

    static final EveryOtherPhaseLimit INSTANCE = new EveryOtherPhaseLimit();

    private EveryOtherPhaseLimit() {
    }

    @Override
    public int remainingUses(List<GameTime> pastUses, GameTime now) {
        Objects.requireNonNull(now, "now");
        boolean blocked = pastUses.stream().anyMatch(use -> use.phase() == now.phase()
                && (use.day() == now.day() || use.day() == now.day() - 1));
        return blocked ? 0 : 1;
    }

    @Override
    public String description() {
        return "1 per phase, not two days in a row";
    }

    @Override
    public String toString() {
        return "UsageLimit[" + description() + "]";
    }
}
