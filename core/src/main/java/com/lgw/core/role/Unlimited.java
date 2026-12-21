package com.lgw.core.role;

import com.lgw.core.domain.GameTime;

import java.util.List;

/**
 * An ability that can be used any number of times.
 */
final class Unlimited implements UsageLimit {

    static final Unlimited INSTANCE = new Unlimited();

    private Unlimited() {
    }

    @Override
    public int remainingUses(List<GameTime> pastUses, GameTime now) {
        return Integer.MAX_VALUE;
    }

    @Override
    public String description() {
        return "unlimited";
    }

    @Override
    public String toString() {
        return "UsageLimit[unlimited]";
    }
}
