package com.lgw.core.role;

import com.lgw.core.domain.GameTime;

/**
 * At most a number of uses during the whole game.
 */
public final class PerGameLimit extends CountingLimit {

    public PerGameLimit(int maxUses) {
        super(maxUses);
    }

    @Override
    protected boolean sameWindow(GameTime use, GameTime now) {
        return true;
    }

    @Override
    protected String windowName() {
        return "game";
    }
}
