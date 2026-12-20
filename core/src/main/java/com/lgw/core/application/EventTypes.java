package com.lgw.core.application;

import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;

/**
 * Protocol names of the game events.
 */
public final class EventTypes {

    public static final String KILL_PLAYER = "KILL_PLAYER";
    public static final String MOVE_PLAYER = "MOVE_PLAYER";

    private EventTypes() {
    }

    public static String of(GameEvent event) {
        return switch (event) {
            case KillPlayerEvent ignored -> KILL_PLAYER;
            case MovePlayerEvent ignored -> MOVE_PLAYER;
        };
    }
}
