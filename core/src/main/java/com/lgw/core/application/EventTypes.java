package com.lgw.core.application;

import com.lgw.core.game.event.BreakTieEvent;
import com.lgw.core.game.event.GameEvent;
import com.lgw.core.game.event.KillPlayerEvent;
import com.lgw.core.game.event.MovePlayerEvent;
import com.lgw.core.game.event.NameSuccessorEvent;
import com.lgw.core.game.event.RemoveCorpseEvent;
import com.lgw.core.game.event.SendCoupleMessageEvent;
import com.lgw.core.game.event.SkipPhaseEvent;
import com.lgw.core.game.event.UseAbilityEvent;

/**
 * Protocol names of the game events.
 */
public final class EventTypes {

    public static final String KILL_PLAYER = "KILL_PLAYER";
    public static final String MOVE_PLAYER = "MOVE_PLAYER";
    public static final String USE_ABILITY = "USE_ABILITY";
    public static final String SEND_COUPLE_MESSAGE = "SEND_COUPLE_MESSAGE";
    public static final String SKIP_PHASE = "SKIP_PHASE";
    public static final String BREAK_TIE = "BREAK_TIE";
    public static final String NAME_SUCCESSOR = "NAME_SUCCESSOR";
    public static final String REMOVE_CORPSE = "REMOVE_CORPSE";

    private EventTypes() {
    }

    public static String of(GameEvent event) {
        return switch (event) {
            case KillPlayerEvent ignored -> KILL_PLAYER;
            case MovePlayerEvent ignored -> MOVE_PLAYER;
            case UseAbilityEvent ignored -> USE_ABILITY;
            case SendCoupleMessageEvent ignored -> SEND_COUPLE_MESSAGE;
            case SkipPhaseEvent ignored -> SKIP_PHASE;
            case BreakTieEvent ignored -> BREAK_TIE;
            case NameSuccessorEvent ignored -> NAME_SUCCESSOR;
            case RemoveCorpseEvent ignored -> REMOVE_CORPSE;
        };
    }
}
