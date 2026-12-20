package com.lgw.core.application;

import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.KillPlayerEvent;

/**
 * Protocol names of the game events.
 */
public final class EventTypes {

    public static final String KILL_PLAYER = "KILL_PLAYER";

    private EventTypes() {
    }

    public static String of(GameEvent event) {
        return switch (event) {
            case KillPlayerEvent ignored -> KILL_PLAYER;
        };
    }
}
