package com.lgw.core.role;

import com.lgw.core.domain.GameTime;

/**
 * At most a number of uses during each phase: the count starts again with every day and every night.
 */
public final class PerPhaseLimit extends CountingLimit {

    public PerPhaseLimit(int maxUses) {
        super(maxUses);
    }

    @Override
    protected boolean sameWindow(GameTime use, GameTime now) {
        return use.equals(now);
    }

    @Override
    protected String windowName() {
        return "phase";
    }
}
